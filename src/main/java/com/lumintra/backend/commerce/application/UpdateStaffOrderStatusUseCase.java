package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.request.UpdateStaffOrderStatusRequest;
import com.lumintra.backend.commerce.api.response.StaffOrderStatusResponse;
import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderDeliveryEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.mapper.OrderMapper;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OwnedCharacterRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.PaymentTransactionRepository;
import com.lumintra.backend.device.domain.service.LedInventoryService;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.commerce.InsufficientStockException;
import com.lumintra.backend.shared.exception.commerce.OrderNotFoundException;
import com.lumintra.backend.shared.exception.commerce.OrderStatusTransitionException;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UpdateStaffOrderStatusUseCase {

    private static final Logger log = LoggerFactory.getLogger(UpdateStaffOrderStatusUseCase.class);
    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final OrderRepository orderRepository;
    private final OrderDeliveryRepository orderDeliveryRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemFulfillmentRepository orderItemFulfillmentRepository;
    private final OwnedCharacterRepository ownedCharacterRepository;
    private final CustomerSubscriptionRepository customerSubscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final ProductLookupService productLookupService;
    private final BundleLookupService bundleLookupService;
    private final LedInventoryService ledInventoryService;
    private final LedInstanceFulfillmentPort ledInstanceFulfillmentPort;
    private final OrderMapper orderMapper;

    @Transactional
    public StaffOrderStatusResponse execute(
            String authenticatedSubject,
            Long orderId,
            UpdateStaffOrderStatusRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        Long employeeAccountId = internalEmployeeAccessService
                .requireActiveEmployeeAccountId(authenticatedSubject, ALLOWED_ROLES);

        OrderStatus targetStatus = request.toOrderStatus();

        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> {
                    log.warn("Staff status update order not found [orderId={}] [employeeAccountId={}]",
                            orderId, employeeAccountId);
                    return new OrderNotFoundException("Order not found.");
                });

        OrderStatus previousStatus = order.getStatus();
        order.validateStaffTransition(targetStatus);

        OrderDeliveryEntity delivery = null;
        if (previousStatus == OrderStatus.DELIVERY_FAILED
                && (targetStatus == OrderStatus.PROCESSING || targetStatus == OrderStatus.REFUND)) {
            delivery = orderDeliveryRepository.findByOrder_OrderId(orderId).orElse(null);
        }

        OrderStatus effectiveTargetStatus = targetStatus;
        List<Long> intactRedeliveryInstanceIds = List.of();
        Map<Long, Long> replacementStockToDeduct = Collections.emptyMap();

        if (previousStatus == OrderStatus.DELIVERY_FAILED && targetStatus == OrderStatus.PROCESSING && delivery != null) {
            delivery.validateRedeliveryAllowed();
            if (order.getOrderType() != OrderType.DIGITAL) {
                delivery.validateReturnInspected();

                List<OrderItemEntity> orderItems = orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(orderId);
                Map<Long, Long> requiredByModel = collectLedHardwareQuantities(orderId, orderItems);
                long requiredTotal = requiredByModel.values().stream().mapToLong(Long::longValue).sum();

                List<OrderItemFulfillmentEntity> linkedFulfillments =
                        orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(orderId);
                intactRedeliveryInstanceIds = linkedFulfillments.stream()
                        .map(OrderItemFulfillmentEntity::getInstanceId)
                        .filter(Objects::nonNull)
                        .toList();

                if (intactRedeliveryInstanceIds.size() < requiredTotal) {
                    replacementStockToDeduct = computeMissingHardwareByModel(requiredByModel, intactRedeliveryInstanceIds);
                    if (!replacementStockToDeduct.isEmpty()
                            && !ledInventoryService.deductStocksIfAvailable(replacementStockToDeduct)) {
                        throw new InsufficientStockException(
                                "Insufficient LED stock to replace damaged hardware for redelivery.");
                    }
                    effectiveTargetStatus = OrderStatus.PARTIALLY_FULFILLED;
                }
            }
        }

        Instant updatedAt = Instant.now();
        int updatedRows = orderRepository.updateStatusIfCurrent(
                orderId,
                previousStatus,
                effectiveTargetStatus,
                updatedAt
        );
        if (updatedRows == 0) {
            log.warn("Concurrent order status transition conflict [orderId={}] [expectedStatus={}] [targetStatus={}] [employeeAccountId={}]",
                    orderId, previousStatus, effectiveTargetStatus, employeeAccountId);
            throw new OrderStatusTransitionException(
                    "Order status changed concurrently and can no longer transition from "
                            + previousStatus + " to " + effectiveTargetStatus + ".");
        }

        if (previousStatus == OrderStatus.DELIVERY_FAILED
                && targetStatus == OrderStatus.PROCESSING
                && !intactRedeliveryInstanceIds.isEmpty()) {
            ledInstanceFulfillmentPort.markInTransitForRedelivery(intactRedeliveryInstanceIds);
        }

        Map<Long, Long> restoredLedStocks = Collections.emptyMap();
        int releasedInstances = 0;
        int revokedCharacters = 0;
        int revokedSubscriptions = 0;
        int refundedPayments = 0;

        if (targetStatus == OrderStatus.CANCELED || targetStatus == OrderStatus.REFUND) {
            List<OrderItemEntity> orderItems = orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(orderId);
            boolean inspectedReturnRefund = previousStatus == OrderStatus.DELIVERY_FAILED
                    && targetStatus == OrderStatus.REFUND
                    && delivery != null
                    && delivery.isReturnInspected();

            if (targetStatus == OrderStatus.REFUND) {
                List<OrderItemFulfillmentEntity> fulfillments =
                        orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(orderId);
                if (inspectedReturnRefund) {
                    // Only restore stock for intact units that remain linked; damaged units were already DECOMMISSIONED & unlinked.
                    restoredLedStocks = collectModelQuantitiesFromFulfillments(fulfillments);
                } else {
                    restoredLedStocks = collectLedHardwareQuantities(orderId, orderItems);
                }
                if (!restoredLedStocks.isEmpty()) {
                    ledInventoryService.restoreStocks(restoredLedStocks);
                }
                releasedInstances = releaseFulfilledLedInstances(fulfillments);
                revokedCharacters = revokeOwnedCharacters(order.getCustomerId(), orderItems, updatedAt);
                revokedSubscriptions = revokeCustomerSubscriptions(order.getCustomerId(), orderItems, updatedAt);
                orderDeliveryRepository.markReturnedOnRefund(orderId, request.normalizedReason(), updatedAt);
            } else {
                restoredLedStocks = collectLedHardwareQuantities(orderId, orderItems);
                if (!restoredLedStocks.isEmpty()) {
                    ledInventoryService.restoreStocks(restoredLedStocks);
                }
            }
        } else if (targetStatus == OrderStatus.REFUNDED) {
            refundedPayments = paymentTransactionRepository.markRefundedByOrderId(orderId);
            if (request.normalizedReason() != null) {
                orderDeliveryRepository.markReturnedOnRefund(orderId, request.normalizedReason(), updatedAt);
            }
        }

        log.info("Order status updated by staff [orderId={}] [employeeAccountId={}] [previousStatus={}] [newStatus={}] [restoredLedModels={}] [deductedReplacementModels={}] [releasedInstances={}] [revokedCharacters={}] [revokedSubscriptions={}] [refundedPayments={}]",
                orderId, employeeAccountId, previousStatus, effectiveTargetStatus,
                restoredLedStocks.size(), replacementStockToDeduct.size(), releasedInstances, revokedCharacters, revokedSubscriptions, refundedPayments);

        return orderMapper.toStaffOrderStatusResponse(orderId, previousStatus, effectiveTargetStatus, updatedAt);
    }

    private int releaseFulfilledLedInstances(List<OrderItemFulfillmentEntity> fulfillments) {
        if (fulfillments == null || fulfillments.isEmpty()) {
            return 0;
        }
        orderItemFulfillmentRepository.deleteAll(fulfillments);
        for (OrderItemFulfillmentEntity fulfillment : fulfillments) {
            ledInstanceFulfillmentPort.releaseToStock(fulfillment.getInstanceId());
        }
        return fulfillments.size();
    }

    private Map<Long, Long> computeMissingHardwareByModel(
            Map<Long, Long> requiredByModel,
            List<Long> linkedInstanceIds) {
        if (requiredByModel.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Long> linkedByModel = new HashMap<>();
        if (!linkedInstanceIds.isEmpty()) {
            for (FulfillmentDeviceSnapshot device : ledInstanceFulfillmentPort.findDevicesByInstanceIds(linkedInstanceIds)) {
                if (device.modelId() != null) {
                    linkedByModel.merge(device.modelId(), 1L, Long::sum);
                }
            }
        }
        Map<Long, Long> missing = new HashMap<>();
        for (Map.Entry<Long, Long> entry : requiredByModel.entrySet()) {
            long required = entry.getValue();
            long linked = linkedByModel.getOrDefault(entry.getKey(), 0L);
            if (required > linked) {
                missing.put(entry.getKey(), required - linked);
            }
        }
        return missing;
    }

    private Map<Long, Long> collectModelQuantitiesFromFulfillments(List<OrderItemFulfillmentEntity> fulfillments) {
        if (fulfillments == null || fulfillments.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> instanceIds = fulfillments.stream()
                .map(OrderItemFulfillmentEntity::getInstanceId)
                .filter(Objects::nonNull)
                .toList();
        if (instanceIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Long> quantitiesByModel = new HashMap<>();
        for (FulfillmentDeviceSnapshot device : ledInstanceFulfillmentPort.findDevicesByInstanceIds(instanceIds)) {
            if (device.modelId() != null) {
                quantitiesByModel.merge(device.modelId(), 1L, Long::sum);
            }
        }
        return quantitiesByModel;
    }

    private int revokeOwnedCharacters(Long customerId, List<OrderItemEntity> items, Instant updatedAt) {
        if (customerId == null || items.isEmpty()) {
            return 0;
        }
        List<Long> orderItemIds = items.stream()
                .map(OrderItemEntity::getOrderItemId)
                .filter(Objects::nonNull)
                .toList();
        if (orderItemIds.isEmpty()) {
            return 0;
        }
        return ownedCharacterRepository.revokeByCustomerIdAndOrderItemIds(customerId, orderItemIds, updatedAt);
    }

    private int revokeCustomerSubscriptions(Long customerId, List<OrderItemEntity> items, Instant updatedAt) {
        if (customerId == null || items.isEmpty()) {
            return 0;
        }
        List<Long> orderItemIds = items.stream()
                .map(OrderItemEntity::getOrderItemId)
                .filter(Objects::nonNull)
                .toList();
        if (orderItemIds.isEmpty()) {
            return 0;
        }
        return customerSubscriptionRepository.revokeByCustomerIdAndOrderItemIds(customerId, orderItemIds, updatedAt);
    }

    private Map<Long, Long> collectLedHardwareQuantities(Long orderId, List<OrderItemEntity> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyMap();
        }

        Set<Long> productIds = items.stream()
                .map(OrderItemEntity::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, ProductSnapshot> productsById = productLookupService.findSnapshotsByIds(productIds);
        Map<Long, Optional<BundleSnapshot>> bundleCache = new HashMap<>();
        Map<Long, Long> quantitiesByModelId = new HashMap<>();

        for (OrderItemEntity item : items) {
            if (item.getQuantity() <= 0 || item.getProductId() == null) {
                continue;
            }
            ProductSnapshot product = productsById.get(item.getProductId());
            if (product == null) {
                log.warn("Skipping LED stock restoration for missing product snapshot [orderId={}] [productId={}]",
                        orderId, item.getProductId());
                continue;
            }

            if (product.productType() == ProductType.LED) {
                long modelId = ledInventoryService
                        .findModelIdByLedProductId(product.productId())
                        .orElse(product.productId());
                quantitiesByModelId.merge(modelId, (long) item.getQuantity(), Math::addExact);
            } else if (product.productType() == ProductType.BUNDLE) {
                Optional<BundleSnapshot> bundleOpt = bundleCache.computeIfAbsent(
                        product.productId(),
                        bundleLookupService::findByProductId
                );
                if (bundleOpt.isEmpty()) {
                    log.warn("Skipping bundle LED stock restoration for missing bundle snapshot [orderId={}] [productId={}]",
                            orderId, product.productId());
                    continue;
                }
                List<BundleSnapshot.BundleItemSnapshot> bundleItems = bundleOpt.get().items();
                if (bundleItems == null) {
                    continue;
                }
                for (BundleSnapshot.BundleItemSnapshot bundleItem : bundleItems) {
                    if (bundleItem.itemType() == BundleItemType.LED
                            && bundleItem.modelId() != null
                            && bundleItem.quantity() > 0) {
                        long restoreQuantity = Math.multiplyExact(
                                (long) bundleItem.quantity(),
                                (long) item.getQuantity()
                        );
                        quantitiesByModelId.merge(bundleItem.modelId(), restoreQuantity, Math::addExact);
                    }
                }
            }
        }

        return quantitiesByModelId;
    }
}

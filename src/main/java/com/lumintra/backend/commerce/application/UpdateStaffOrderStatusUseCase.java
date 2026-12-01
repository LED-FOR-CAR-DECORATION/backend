package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.request.UpdateStaffOrderStatusRequest;
import com.lumintra.backend.commerce.api.response.StaffOrderStatusResponse;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.mapper.OrderMapper;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OwnedCharacterRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.PaymentTransactionRepository;
import com.lumintra.backend.device.domain.service.LedInventoryService;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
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

        if (previousStatus == OrderStatus.DELIVERY_FAILED && targetStatus == OrderStatus.PROCESSING) {
            orderDeliveryRepository.findByOrder_OrderId(orderId)
                    .ifPresent(delivery -> delivery.validateRedeliveryAllowed());
        }

        Instant updatedAt = Instant.now();
        int updatedRows = orderRepository.updateStatusIfCurrent(
                orderId,
                previousStatus,
                targetStatus,
                updatedAt
        );
        if (updatedRows == 0) {
            log.warn("Concurrent order status transition conflict [orderId={}] [expectedStatus={}] [targetStatus={}] [employeeAccountId={}]",
                    orderId, previousStatus, targetStatus, employeeAccountId);
            throw new OrderStatusTransitionException(
                    "Order status changed concurrently and can no longer transition from "
                            + previousStatus + " to " + targetStatus + ".");
        }

        Map<Long, Long> restoredLedStocks = Collections.emptyMap();
        int releasedInstances = 0;
        int revokedCharacters = 0;
        int refundedPayments = 0;

        if (targetStatus == OrderStatus.CANCELED || targetStatus == OrderStatus.REFUND) {
            List<OrderItemEntity> orderItems = orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(orderId);
            restoredLedStocks = collectLedHardwareQuantities(orderId, orderItems);
            if (!restoredLedStocks.isEmpty()) {
                ledInventoryService.restoreStocks(restoredLedStocks);
            }

            if (targetStatus == OrderStatus.REFUND) {
                releasedInstances = releaseFulfilledLedInstances(orderId);
                revokedCharacters = revokeOwnedCharacters(order.getCustomerId(), orderItems, updatedAt);
                orderDeliveryRepository.markReturnedOnRefund(orderId, request.normalizedReason(), updatedAt);
            }
        } else if (targetStatus == OrderStatus.REFUNDED) {
            refundedPayments = paymentTransactionRepository.markRefundedByOrderId(orderId);
            if (request.normalizedReason() != null) {
                orderDeliveryRepository.markReturnedOnRefund(orderId, request.normalizedReason(), updatedAt);
            }
        }

        log.info("Order status updated by staff [orderId={}] [employeeAccountId={}] [previousStatus={}] [newStatus={}] [restoredLedModels={}] [releasedInstances={}] [revokedCharacters={}] [refundedPayments={}]",
                orderId, employeeAccountId, previousStatus, targetStatus,
                restoredLedStocks.size(), releasedInstances, revokedCharacters, refundedPayments);

        return orderMapper.toStaffOrderStatusResponse(orderId, previousStatus, targetStatus, updatedAt);
    }

    private int releaseFulfilledLedInstances(Long orderId) {
        List<OrderItemFulfillmentEntity> fulfillments =
                orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(orderId);
        if (fulfillments.isEmpty()) {
            return 0;
        }
        orderItemFulfillmentRepository.deleteAll(fulfillments);
        for (OrderItemFulfillmentEntity fulfillment : fulfillments) {
            ledInstanceFulfillmentPort.releaseToStock(fulfillment.getInstanceId());
        }
        return fulfillments.size();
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

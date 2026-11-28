package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.response.OrderFulfillmentOptionsResponse;
import com.lumintra.backend.commerce.api.response.OrderFulfillmentOptionsResponse.Device;
import com.lumintra.backend.commerce.api.response.OrderFulfillmentOptionsResponse.ItemOptions;
import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.commerce.OrderNotFoundException;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * PERF-05: staff device-linking screen in one call. Previously the client loaded every LED model, the bundle detail
 * of each bundle line, and every IN_STOCK and every instance of each model page by page.
 */
@Service
@RequiredArgsConstructor
public class GetOrderFulfillmentOptionsUseCase {

    static final int CANDIDATES_PER_MODEL = 50;
    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemFulfillmentRepository orderItemFulfillmentRepository;
    private final ProductLookupService productLookupService;
    private final BundleLookupService bundleLookupService;
    private final LedInstanceFulfillmentPort ledInstanceFulfillmentPort;

    @Transactional(readOnly = true)
    public OrderFulfillmentOptionsResponse execute(String authenticatedSubject, Long orderId) {
        internalEmployeeAccessService.requireActiveEmployeeAccountId(authenticatedSubject, ALLOWED_ROLES);

        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + orderId));

        List<OrderItemEntity> lines = orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(orderId);
        Set<Long> productIds = lines.stream()
                .map(OrderItemEntity::getProductId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, ProductSnapshot> productsById = productIds.isEmpty()
                ? Collections.emptyMap()
                : productLookupService.findSnapshotsByIds(productIds);

        // Devices already linked to the order, grouped by line.
        List<OrderItemFulfillmentEntity> fulfillments = orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(orderId);
        Map<Long, Long> lineByInstanceId = new HashMap<>();
        for (OrderItemFulfillmentEntity fulfillment : fulfillments) {
            lineByInstanceId.put(fulfillment.getInstanceId(), fulfillment.getOrderItem().getOrderItemId());
        }
        Map<Long, List<Device>> linkedByLine = new HashMap<>();
        for (FulfillmentDeviceSnapshot device : ledInstanceFulfillmentPort.findDevicesByInstanceIds(lineByInstanceId.keySet())) {
            Long lineId = lineByInstanceId.get(device.instanceId());
            linkedByLine.computeIfAbsent(lineId, ignored -> new ArrayList<>()).add(toDevice(device, lineId));
        }

        // Hardware lines only, in order.
        List<OrderItemEntity> hardwareLines = new ArrayList<>();
        Map<Long, FulfillmentRequirements.Requirement> requirementByLine = new HashMap<>();
        Map<Long, List<Long>> modelIdsByLine = new HashMap<>();
        long orderRequired = 0;
        for (OrderItemEntity line : lines) {
            ProductSnapshot product = productsById.get(line.getProductId());
            Optional<FulfillmentRequirements.Requirement> requirement =
                    FulfillmentRequirements.tryResolve(line, product, bundleLookupService);
            if (requirement.isEmpty()) {
                continue;
            }
            hardwareLines.add(line);
            requirementByLine.put(line.getOrderItemId(), requirement.get());
            modelIdsByLine.put(line.getOrderItemId(), modelIdsOf(requirement.get()));
            orderRequired += totalLedUnits(line, product);
        }

        // Candidates once per model, shared by every line using that model.
        Map<Long, List<Device>> candidatesByModel = new HashMap<>();
        Map<Long, Long> inStockCountByModel = new HashMap<>();
        modelIdsByLine.values().stream().flatMap(List::stream).distinct().forEach(modelId -> {
            candidatesByModel.put(modelId, ledInstanceFulfillmentPort.findInStockDevices(modelId, CANDIDATES_PER_MODEL)
                    .stream().map(device -> toDevice(device, null)).toList());
            inStockCountByModel.put(modelId, ledInstanceFulfillmentPort.countInStockDevices(modelId));
        });

        List<ItemOptions> items = new ArrayList<>();
        for (OrderItemEntity line : hardwareLines) {
            ProductSnapshot product = productsById.get(line.getProductId());
            List<Long> lineModelIds = modelIdsByLine.get(line.getOrderItemId());
            List<Device> linked = linkedByLine.getOrDefault(line.getOrderItemId(), List.of());
            List<Device> candidates = lineModelIds.stream()
                    .flatMap(modelId -> candidatesByModel.getOrDefault(modelId, List.of()).stream())
                    .toList();
            long inStockCount = lineModelIds.stream()
                    .mapToLong(modelId -> inStockCountByModel.getOrDefault(modelId, 0L))
                    .sum();
            items.add(new ItemOptions(
                    line.getOrderItemId(),
                    line.getProductId(),
                    product.productName(),
                    product.productType().name(),
                    requirementByLine.get(line.getOrderItemId()).requiredCount(),
                    linked.size(),
                    lineModelIds,
                    linked,
                    candidates,
                    inStockCount));
        }

        boolean linkable = order.getStatus() == OrderStatus.PROCESSING
                || order.getStatus() == OrderStatus.PARTIALLY_FULFILLED;
        return new OrderFulfillmentOptionsResponse(
                orderId, order.getStatus(), linkable, orderRequired, fulfillments.size(), items);
    }

    private List<Long> modelIdsOf(FulfillmentRequirements.Requirement requirement) {
        if (!requirement.bundleLedModelIds().isEmpty()) {
            return requirement.bundleLedModelIds();
        }
        return ledInstanceFulfillmentPort.findModelIdByProductId(requirement.fallbackLedProductId())
                .map(List::of)
                .orElse(List.of());
    }

    /** Same rule as {@link LinkOrderFulfillmentDeviceUseCase#calculateTotalRequiredLedUnits}. */
    private long totalLedUnits(OrderItemEntity line, ProductSnapshot product) {
        if (product.productType() == ProductType.LED) {
            return line.getQuantity();
        }
        BundleSnapshot bundle = bundleLookupService.findByProductId(product.productId()).orElse(null);
        if (bundle == null || bundle.items() == null) {
            return 0;
        }
        long total = 0;
        for (BundleSnapshot.BundleItemSnapshot item : bundle.items()) {
            if (item.itemType() == BundleItemType.LED && item.modelId() != null) {
                total += (long) item.quantity() * line.getQuantity();
            }
        }
        return total;
    }

    private static Device toDevice(FulfillmentDeviceSnapshot device, Long orderItemId) {
        return new Device(
                device.instanceId(),
                device.modelId(),
                device.modelName(),
                device.serialNumber(),
                device.macAddress(),
                device.status(),
                orderItemId);
    }
}

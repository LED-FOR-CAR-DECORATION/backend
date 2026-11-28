package com.lumintra.backend.commerce.application;

import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderDeliveryEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.PaymentTransactionEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.PaymentTransactionRepository;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * PERF-01 / PERF-06: loads everything an order detail needs for a whole page of orders with one query per table
 * (items, products, character previews, deliveries, payments), so list endpoints can embed the detail instead of
 * the client fetching it order by order.
 */
@Component
@RequiredArgsConstructor
public class OrderDetailBatchLoader {

    private final OrderItemRepository orderItemRepository;
    private final OrderDeliveryRepository orderDeliveryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final ProductLookupService productLookupService;
    private final CharacterLookupService characterLookupService;

    public OrderDetailBatch load(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return OrderDetailBatch.EMPTY;
        }

        Map<Long, List<OrderItemEntity>> itemsByOrderId = new HashMap<>();
        Set<Long> productIds = new LinkedHashSet<>();
        for (OrderItemEntity item : orderItemRepository.findAllByOrder_OrderIdInOrderByOrderItemIdAsc(orderIds)) {
            itemsByOrderId.computeIfAbsent(item.getOrder().getOrderId(), ignored -> new ArrayList<>()).add(item);
            if (item.getProductId() != null) {
                productIds.add(item.getProductId());
            }
        }

        Map<Long, ProductSnapshot> productsById = productIds.isEmpty()
                ? Collections.emptyMap()
                : productLookupService.findSnapshotsByIds(productIds);

        Set<Long> characterProductIds = productsById.values().stream()
                .filter(product -> product.productType() == ProductType.CHARACTER)
                .map(ProductSnapshot::productId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, String> previewGifUrlsByProductId = characterProductIds.isEmpty()
                ? Collections.emptyMap()
                : characterLookupService.findPreviewGifUrlsByProductIds(characterProductIds);

        Map<Long, OrderDeliveryEntity> deliveriesByOrderId = new HashMap<>();
        for (OrderDeliveryEntity delivery : orderDeliveryRepository.findAllByOrder_OrderIdIn(orderIds)) {
            deliveriesByOrderId.putIfAbsent(delivery.getOrder().getOrderId(), delivery);
        }

        // Latest first, so the first row seen for an order is the one the detail endpoint returns.
        Map<Long, PaymentTransactionEntity> latestPaymentByOrderId = new HashMap<>();
        for (PaymentTransactionEntity payment
                : paymentTransactionRepository.findAllByOrderIdInOrderByCreatedAtDescPaymentIdDesc(orderIds)) {
            latestPaymentByOrderId.putIfAbsent(payment.getOrderId(), payment);
        }

        return new OrderDetailBatch(
                itemsByOrderId, productsById, previewGifUrlsByProductId, deliveriesByOrderId, latestPaymentByOrderId);
    }

    public record OrderDetailBatch(
            Map<Long, List<OrderItemEntity>> itemsByOrderId,
            Map<Long, ProductSnapshot> productsById,
            Map<Long, String> previewGifUrlsByProductId,
            Map<Long, OrderDeliveryEntity> deliveriesByOrderId,
            Map<Long, PaymentTransactionEntity> latestPaymentByOrderId
    ) {
        static final OrderDetailBatch EMPTY = new OrderDetailBatch(
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        public List<OrderItemEntity> items(Long orderId) {
            return itemsByOrderId.getOrDefault(orderId, List.of());
        }

        public OrderDeliveryEntity delivery(Long orderId) {
            return deliveriesByOrderId.get(orderId);
        }

        public PaymentTransactionEntity payment(Long orderId) {
            return latestPaymentByOrderId.get(orderId);
        }
    }
}

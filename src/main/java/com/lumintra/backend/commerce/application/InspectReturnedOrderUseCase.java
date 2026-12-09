package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.request.InspectReturnedOrderRequest;
import com.lumintra.backend.commerce.api.response.InspectReturnedOrderResponse;
import com.lumintra.backend.commerce.domain.model.DeliveryStatus;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.commerce.OrderFulfillmentException;
import com.lumintra.backend.shared.exception.commerce.OrderNotFoundException;
import com.lumintra.backend.shared.exception.commerce.OrderStatusTransitionException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InspectReturnedOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(InspectReturnedOrderUseCase.class);
    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final OrderRepository orderRepository;
    private final OrderDeliveryRepository orderDeliveryRepository;
    private final OrderItemFulfillmentRepository orderItemFulfillmentRepository;
    private final LedInstanceFulfillmentPort ledInstanceFulfillmentPort;
    private final LinkOrderFulfillmentDeviceUseCase linkOrderFulfillmentDeviceUseCase;

    @Transactional
    public InspectReturnedOrderResponse execute(
            String authenticatedSubject,
            Long orderId,
            InspectReturnedOrderRequest request) {
        Objects.requireNonNull(orderId, "orderId must not be null");
        InspectReturnedOrderRequest safeRequest = request != null
                ? request
                : new InspectReturnedOrderRequest(List.of(), null);

        Long employeeAccountId = internalEmployeeAccessService
                .requireActiveEmployeeAccountId(authenticatedSubject, ALLOWED_ROLES);

        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found."));

        if (order.getStatus() != OrderStatus.DELIVERY_FAILED) {
            throw new OrderStatusTransitionException(
                    "Return inspection can only be confirmed when order is in DELIVERY_FAILED status. Current status: "
                            + order.getStatus() + ".");
        }

        List<OrderItemFulfillmentEntity> linkedFulfillments =
                orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(orderId);
        Set<Long> linkedInstanceIds = linkedFulfillments.stream()
                .map(OrderItemFulfillmentEntity::getInstanceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<Long> damagedIds = safeRequest.normalizedDamagedInstanceIds();
        for (Long damagedId : damagedIds) {
            if (!linkedInstanceIds.contains(damagedId)) {
                throw new OrderFulfillmentException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_FULFILLMENT_DEVICE",
                        "LED instance " + damagedId + " is not currently linked to order " + orderId + "."
                );
            }
        }

        List<OrderItemFulfillmentEntity> damagedFulfillments = new ArrayList<>();
        List<Long> decommissionedIds = new ArrayList<>();
        List<Long> intactIds = new ArrayList<>();

        for (OrderItemFulfillmentEntity fulfillment : linkedFulfillments) {
            Long instanceId = fulfillment.getInstanceId();
            if (instanceId != null && damagedIds.contains(instanceId)) {
                damagedFulfillments.add(fulfillment);
                decommissionedIds.add(instanceId);
            } else if (instanceId != null) {
                intactIds.add(instanceId);
            }
        }

        if (!damagedFulfillments.isEmpty()) {
            orderItemFulfillmentRepository.deleteAll(damagedFulfillments);
            ledInstanceFulfillmentPort.markDecommissioned(decommissionedIds);
        }

        if (!intactIds.isEmpty()) {
            ledInstanceFulfillmentPort.markReturned(intactIds);
        }

        Instant inspectedAt = Instant.now();
        String note = safeRequest.normalizedNote();
        orderDeliveryRepository.markReturnInspected(orderId, note, inspectedAt);

        long requiredLedCount = linkOrderFulfillmentDeviceUseCase.calculateTotalRequiredLedUnits(orderId);
        long remainingLinkedCount = intactIds.size();

        log.info("Returned order inspected by staff [orderId={}] [employeeAccountId={}] [decommissioned={}] [intact={}] [remainingLinked={}/{}]",
                orderId, employeeAccountId, decommissionedIds.size(), intactIds.size(), remainingLinkedCount, requiredLedCount);

        return new InspectReturnedOrderResponse(
                orderId,
                order.getStatus(),
                DeliveryStatus.RETURNED,
                decommissionedIds,
                intactIds,
                remainingLinkedCount,
                requiredLedCount,
                inspectedAt,
                note
        );
    }
}

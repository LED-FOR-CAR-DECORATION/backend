package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.api.request.InspectReturnedOrderRequest;
import com.lumintra.backend.commerce.api.response.InspectReturnedOrderResponse;
import com.lumintra.backend.commerce.application.InspectReturnedOrderUseCase;
import com.lumintra.backend.commerce.application.LinkOrderFulfillmentDeviceUseCase;
import com.lumintra.backend.commerce.domain.model.DeliveryStatus;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.commerce.OrderFulfillmentException;
import com.lumintra.backend.shared.exception.commerce.OrderStatusTransitionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspectReturnedOrderUseCaseTest {

    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    @Mock
    private InternalEmployeeAccessService internalEmployeeAccessService;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderDeliveryRepository orderDeliveryRepository;
    @Mock
    private OrderItemFulfillmentRepository orderItemFulfillmentRepository;
    @Mock
    private LedInstanceFulfillmentPort ledInstanceFulfillmentPort;
    @Mock
    private LinkOrderFulfillmentDeviceUseCase linkOrderFulfillmentDeviceUseCase;

    private InspectReturnedOrderUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new InspectReturnedOrderUseCase(
                internalEmployeeAccessService,
                orderRepository,
                orderDeliveryRepository,
                orderItemFulfillmentRepository,
                ledInstanceFulfillmentPort,
                linkOrderFulfillmentDeviceUseCase
        );
    }

    private OrderEntity failedOrder(Long orderId) {
        return OrderEntity.of(
                orderId,
                15L,
                10L,
                new BigDecimal("500000.00"),
                BigDecimal.ZERO,
                new BigDecimal("500000.00"),
                OrderType.PHYSICAL,
                OrderStatus.DELIVERY_FAILED,
                Instant.parse("2026-12-09T12:00:00Z")
        );
    }

    @Test
    @DisplayName("Marks damaged LED instances DECOMMISSIONED + unlinks them, and keeps intact instances RETURNED")
    void execute_withDamagedAndIntactDevices_decommissionsAndUnlinksDamaged() {
        OrderEntity order = failedOrder(104L);
        OrderItemEntity item = OrderItemEntity.create(order, 501L, 2, new BigDecimal("250000.00"));
        item.setOrderItemId(901L);

        OrderItemFulfillmentEntity damagedFulfillment = OrderItemFulfillmentEntity.create(item, 701L);
        OrderItemFulfillmentEntity intactFulfillment = OrderItemFulfillmentEntity.create(item, 702L);

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);
        when(orderRepository.findById(104L)).thenReturn(Optional.of(order));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(104L))
                .thenReturn(List.of(damagedFulfillment, intactFulfillment));
        when(linkOrderFulfillmentDeviceUseCase.calculateTotalRequiredLedUnits(104L)).thenReturn(2L);

        InspectReturnedOrderResponse response = useCase.execute(
                "7",
                104L,
                new InspectReturnedOrderRequest(List.of(701L), "Màn LED #701 bị vỡ khi hoàn hàng")
        );

        assertThat(response.orderId()).isEqualTo(104L);
        assertThat(response.deliveryStatus()).isEqualTo(DeliveryStatus.RETURNED);
        assertThat(response.decommissionedInstanceIds()).containsExactly(701L);
        assertThat(response.intactInstanceIds()).containsExactly(702L);
        assertThat(response.remainingLinkedCount()).isEqualTo(1L);
        assertThat(response.requiredLedCount()).isEqualTo(2L);
        assertThat(response.returnInspectedAt()).isNotNull();

        verify(orderItemFulfillmentRepository).deleteAll(List.of(damagedFulfillment));
        verify(ledInstanceFulfillmentPort).markDecommissioned(List.of(701L));
        verify(ledInstanceFulfillmentPort).markReturned(List.of(702L));
        verify(orderDeliveryRepository).markReturnInspected(eq(104L), eq("Màn LED #701 bị vỡ khi hoàn hàng"), any(Instant.class));
    }

    @Test
    @DisplayName("Marks all intact devices RETURNED without unlinking when damagedInstanceIds is empty")
    void execute_withAllIntactDevices_keepsAllLinkedInReturnedStatus() {
        OrderEntity order = failedOrder(105L);
        OrderItemEntity item = OrderItemEntity.create(order, 501L, 1, new BigDecimal("250000.00"));
        OrderItemFulfillmentEntity intactFulfillment = OrderItemFulfillmentEntity.create(item, 705L);

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);
        when(orderRepository.findById(105L)).thenReturn(Optional.of(order));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(105L))
                .thenReturn(List.of(intactFulfillment));
        when(linkOrderFulfillmentDeviceUseCase.calculateTotalRequiredLedUnits(105L)).thenReturn(1L);

        InspectReturnedOrderResponse response = useCase.execute(
                "7",
                105L,
                new InspectReturnedOrderRequest(List.of(), "Hàng còn nguyên vẹn")
        );

        assertThat(response.decommissionedInstanceIds()).isEmpty();
        assertThat(response.intactInstanceIds()).containsExactly(705L);
        assertThat(response.remainingLinkedCount()).isEqualTo(1L);
        verify(orderItemFulfillmentRepository, never()).deleteAll(any());
        verify(ledInstanceFulfillmentPort, never()).markDecommissioned(any());
        verify(ledInstanceFulfillmentPort).markReturned(List.of(705L));
    }

    @Test
    @DisplayName("Rejects inspection when order is not in DELIVERY_FAILED status or damagedInstanceId is not linked")
    void execute_invalidStatusOrUnlinkedInstance_throwsExpectedException() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity processingOrder = OrderEntity.of(
                106L, 15L, 10L, new BigDecimal("250000.00"), BigDecimal.ZERO, new BigDecimal("250000.00"),
                OrderType.PHYSICAL, OrderStatus.PROCESSING, Instant.parse("2026-12-09T12:00:00Z")
        );
        when(orderRepository.findById(106L)).thenReturn(Optional.of(processingOrder));

        assertThatThrownBy(() -> useCase.execute("7", 106L, new InspectReturnedOrderRequest(List.of(), null)))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessageContaining("DELIVERY_FAILED");

        OrderEntity failedOrder = failedOrder(107L);
        when(orderRepository.findById(107L)).thenReturn(Optional.of(failedOrder));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(107L)).thenReturn(List.of());

        assertThatThrownBy(() -> useCase.execute("7", 107L, new InspectReturnedOrderRequest(List.of(999L), null)))
                .isInstanceOf(OrderFulfillmentException.class)
                .hasMessageContaining("999");
    }
}

package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.api.request.UpdateStaffOrderStatusRequest;
import com.lumintra.backend.commerce.api.response.StaffOrderStatusResponse;
import com.lumintra.backend.commerce.application.UpdateStaffOrderStatusUseCase;
import com.lumintra.backend.commerce.domain.model.DeliveryStatus;
import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.domain.model.ResolvedShippingAddress;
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
import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UpdateStaffOrderStatusUseCaseTest {

    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    @Mock
    private InternalEmployeeAccessService internalEmployeeAccessService;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderDeliveryRepository orderDeliveryRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private OrderItemFulfillmentRepository orderItemFulfillmentRepository;

    @Mock
    private OwnedCharacterRepository ownedCharacterRepository;

    @Mock
    private CustomerSubscriptionRepository customerSubscriptionRepository;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private ProductLookupService productLookupService;

    @Mock
    private BundleLookupService bundleLookupService;

    @Mock
    private LedInventoryService ledInventoryService;

    @Mock
    private LedInstanceFulfillmentPort ledInstanceFulfillmentPort;

    private UpdateStaffOrderStatusUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdateStaffOrderStatusUseCase(
                internalEmployeeAccessService,
                orderRepository,
                orderDeliveryRepository,
                orderItemRepository,
                orderItemFulfillmentRepository,
                ownedCharacterRepository,
                customerSubscriptionRepository,
                paymentTransactionRepository,
                productLookupService,
                bundleLookupService,
                ledInventoryService,
                ledInstanceFulfillmentPort,
                new OrderMapper()
        );
    }

    private OrderEntity sampleOrder(Long orderId, OrderStatus status, OrderType orderType) {
        return OrderEntity.of(
                orderId,
                15L,
                10L,
                new BigDecimal("250000.00"),
                BigDecimal.ZERO,
                new BigDecimal("250000.00"),
                orderType,
                status,
                Instant.parse("2026-11-12T12:00:00Z")
        );
    }

    @Test
    @DisplayName("COM-12 UTCID01 [N]: Active staff transitions DELIVERY_FAILED->PROCESSING without touching LED stock")
    void execute_deliveryFailedToProcessing_succeedsWithoutStockChanges() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(103L, OrderStatus.DELIVERY_FAILED, OrderType.MIXED);
        when(orderRepository.findById(103L)).thenReturn(Optional.of(failedOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(103L), eq(OrderStatus.DELIVERY_FAILED), eq(OrderStatus.PROCESSING), any(Instant.class)))
                .thenReturn(1);

        StaffOrderStatusResponse retryResponse = useCase.execute(
                "7", 103L, new UpdateStaffOrderStatusRequest("PROCESSING"));

        assertThat(retryResponse.orderId()).isEqualTo(103L);
        assertThat(retryResponse.previousStatus()).isEqualTo(OrderStatus.DELIVERY_FAILED);
        assertThat(retryResponse.status()).isEqualTo(OrderStatus.PROCESSING);
        assertThat(retryResponse.updatedAt()).isNotNull();

        verifyNoInteractions(orderItemRepository, productLookupService, bundleLookupService, ledInventoryService);
    }

    @Test
    @DisplayName("COM-12 UTCID02 [N]: Canceling PENDING_PAYMENT order aggregates direct LED and BUNDLE LED component quantities and restores stock")
    void execute_pendingPaymentToCanceled_restoresDirectAndBundleLedStocks() {
        Long orderId = 104L;
        OrderEntity order = sampleOrder(orderId, OrderStatus.PENDING_PAYMENT, OrderType.MIXED);

        OrderItemEntity directLedItem = OrderItemEntity.create(order, 5L, 2, new BigDecimal("200000.00"));
        OrderItemEntity bundleItem = OrderItemEntity.create(order, 20L, 3, new BigDecimal("350000.00"));
        OrderItemEntity characterItem = OrderItemEntity.create(order, 8L, 1, new BigDecimal("50000.00"));

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.updateStatusIfCurrent(
                eq(orderId), eq(OrderStatus.PENDING_PAYMENT), eq(OrderStatus.CANCELED), any(Instant.class)))
                .thenReturn(1);
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(orderId))
                .thenReturn(List.of(directLedItem, bundleItem, characterItem));

        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(5L, 20L, 8L))))
                .thenReturn(Map.of(
                        5L, new ProductSnapshot(5L, "LED Matrix v1", ProductType.LED, null,
                                new BigDecimal("200000.00"), ProductStatus.PUBLISHED),
                        20L, new ProductSnapshot(20L, "Holiday LED Bundle", ProductType.BUNDLE, null,
                                new BigDecimal("350000.00"), ProductStatus.UNPUBLISHED),
                        8L, new ProductSnapshot(8L, "Pixel Cat", ProductType.CHARACTER, null,
                                new BigDecimal("50000.00"), ProductStatus.PUBLISHED)
                ));

        when(bundleLookupService.findByProductId(20L))
                .thenReturn(Optional.of(new BundleSnapshot(
                        301L,
                        20L,
                        "Holiday LED Bundle",
                        new BigDecimal("350000.00"),
                        "EXPIRED",
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-02-01T00:00:00Z"),
                        List.of(
                                new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.LED, 5L, null, 1),
                                new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.LED, 9L, null, 2),
                                new BundleSnapshot.BundleItemSnapshot(3L, BundleItemType.CHARACTER, null, 77L, 1)
                        )
                )));

        StaffOrderStatusResponse response = useCase.execute(
                "7", orderId, new UpdateStaffOrderStatusRequest("CANCELLED"));

        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.previousStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(response.updatedAt()).isNotNull();

        // Model 5: 2 direct + (1 * 3) from bundle = 5; Model 9: (2 * 3) from bundle = 6
        verify(ledInventoryService).restoreStocks(Map.of(5L, 5L, 9L, 6L));
    }

    @Test
    @DisplayName("COM-12 UTCID03 [B]: Canceling digital-only or missing-snapshot orders completes without failing or restoring stock")
    void execute_cancelWithDigitalOnlyOrMissingSnapshots_skipsLedRestoreGracefully() {
        Long digitalOrderId = 105L;
        OrderEntity digitalOrder = sampleOrder(digitalOrderId, OrderStatus.PENDING_PAYMENT, OrderType.DIGITAL);
        OrderItemEntity subscriptionItem = OrderItemEntity.create(digitalOrder, 30L, 1, new BigDecimal("99000.00"));
        OrderItemEntity missingProductItem = OrderItemEntity.create(digitalOrder, 999L, 1, new BigDecimal("10000.00"));
        OrderItemEntity missingBundleItem = OrderItemEntity.create(digitalOrder, 40L, 2, new BigDecimal("150000.00"));

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);
        when(orderRepository.findById(digitalOrderId)).thenReturn(Optional.of(digitalOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(digitalOrderId), eq(OrderStatus.PENDING_PAYMENT), eq(OrderStatus.CANCELED), any(Instant.class)))
                .thenReturn(1);
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(digitalOrderId))
                .thenReturn(List.of(subscriptionItem, missingProductItem, missingBundleItem));
        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(30L, 999L, 40L))))
                .thenReturn(Map.of(
                        30L, new ProductSnapshot(30L, "Pro Monthly", ProductType.SUBSCRIPTION, null,
                                new BigDecimal("99000.00"), ProductStatus.PUBLISHED),
                        40L, new ProductSnapshot(40L, "Deleted Bundle", ProductType.BUNDLE, null,
                                new BigDecimal("150000.00"), ProductStatus.ARCHIVED)
                ));
        when(bundleLookupService.findByProductId(40L)).thenReturn(Optional.empty());

        StaffOrderStatusResponse response = useCase.execute(
                "7", digitalOrderId, new UpdateStaffOrderStatusRequest("CANCELED"));

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELED);
        verifyNoInteractions(ledInventoryService);

        Long emptyOrderId = 106L;
        OrderEntity emptyOrder = sampleOrder(emptyOrderId, OrderStatus.PENDING_PAYMENT, OrderType.PHYSICAL);
        when(orderRepository.findById(emptyOrderId)).thenReturn(Optional.of(emptyOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(emptyOrderId), eq(OrderStatus.PENDING_PAYMENT), eq(OrderStatus.CANCELED), any(Instant.class)))
                .thenReturn(1);
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(emptyOrderId))
                .thenReturn(Collections.emptyList());

        StaffOrderStatusResponse emptyResponse = useCase.execute(
                "7", emptyOrderId, new UpdateStaffOrderStatusRequest("CANCELED"));

        assertThat(emptyResponse.status()).isEqualTo(OrderStatus.CANCELED);
        verifyNoInteractions(ledInventoryService);
    }

    @Test
    @DisplayName("COM-12 UTCID04 [A]: Disallowed transitions (including DELIVERED->COMPLETED) and concurrent status conflicts throw OrderStatusTransitionException before stock restoration")
    void execute_invalidTransitionOrConcurrentConflict_throwsTransitionExceptionWithoutRestoringStock() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity deliveredOrder = sampleOrder(102L, OrderStatus.DELIVERED, OrderType.PHYSICAL);
        when(orderRepository.findById(102L)).thenReturn(Optional.of(deliveredOrder));

        assertThatThrownBy(() -> useCase.execute("7", 102L, new UpdateStaffOrderStatusRequest("COMPLETED")))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessage("Cannot transition order status from DELIVERED to COMPLETED.");

        OrderEntity processingOrder = sampleOrder(107L, OrderStatus.PROCESSING, OrderType.PHYSICAL);
        when(orderRepository.findById(107L)).thenReturn(Optional.of(processingOrder));

        assertThatThrownBy(() -> useCase.execute("7", 107L, new UpdateStaffOrderStatusRequest("CANCELED")))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessage("Cannot transition order status from PROCESSING to CANCELED.");

        OrderEntity pendingOrder = sampleOrder(108L, OrderStatus.PENDING_PAYMENT, OrderType.PHYSICAL);
        when(orderRepository.findById(108L)).thenReturn(Optional.of(pendingOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(108L), eq(OrderStatus.PENDING_PAYMENT), eq(OrderStatus.CANCELED), any(Instant.class)))
                .thenReturn(0);

        assertThatThrownBy(() -> useCase.execute("7", 108L, new UpdateStaffOrderStatusRequest("CANCELLED")))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessageContaining("concurrently");

        verifyNoInteractions(orderItemRepository, productLookupService, bundleLookupService, ledInventoryService);
    }

    @Test
    @DisplayName("COM-12 UTCID05 [A]: Denies stale/invalid employees, throws OrderNotFoundException when missing, and propagates storage failures")
    void execute_unauthorizedNotFoundOrStorageFailure_throwsExpectedException() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES))
                .thenThrow(new AccessDeniedException("Authorized internal role is required."));

        assertThatThrownBy(() -> useCase.execute("7", 102L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(AccessDeniedException.class);

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("bad", ALLOWED_ROLES))
                .thenThrow(new InvalidCredentialsException("Invalid authenticated account."));

        assertThatThrownBy(() -> useCase.execute("bad", 102L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(InvalidCredentialsException.class);

        verifyNoInteractions(orderRepository, orderItemRepository, productLookupService, bundleLookupService, ledInventoryService);

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("8", ALLOWED_ROLES)).thenReturn(8L);
        when(orderRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("8", 999L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessage("Order not found.");

        when(orderRepository.findById(109L))
                .thenThrow(new IllegalStateException("PostgreSQL timeout"));

        assertThatThrownBy(() -> useCase.execute("8", 109L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PostgreSQL timeout");
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> PROCESSING is rejected when max 2 redeliveries (3 attempts) already reached")
    void execute_deliveryFailedToProcessing_maxRedeliveriesReached_throwsOrderStatusTransitionException() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(120L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity exhaustedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        exhaustedDelivery.setDeliveryStatus(DeliveryStatus.FAILED);
        exhaustedDelivery.setDeliveryAttemptCount(OrderDeliveryEntity.MAX_DELIVERY_ATTEMPTS);

        when(orderRepository.findById(120L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(120L)).thenReturn(Optional.of(exhaustedDelivery));

        assertThatThrownBy(() -> useCase.execute("7", 120L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessageContaining("maximum number of redelivery attempts");
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> REFUND restores LED stock, releases linked LED instances, revokes owned characters, and marks delivery RETURNED")
    void execute_deliveryFailedToRefund_restoresStockReleasesInstancesAndRevokesCharacters() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedMixedOrder = sampleOrder(121L, OrderStatus.DELIVERY_FAILED, OrderType.MIXED);
        OrderItemEntity ledItem = OrderItemEntity.create(failedMixedOrder, 501L, 1, new BigDecimal("250000.00"));
        ledItem.setOrderItemId(901L);
        OrderItemEntity charItem = OrderItemEntity.create(failedMixedOrder, 502L, 1, new BigDecimal("50000.00"));
        charItem.setOrderItemId(902L);

        OrderItemFulfillmentEntity fulfillment = OrderItemFulfillmentEntity.create(ledItem, 777L);

        when(orderRepository.findById(121L)).thenReturn(Optional.of(failedMixedOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(121L), eq(OrderStatus.DELIVERY_FAILED), eq(OrderStatus.REFUND), any(Instant.class)))
                .thenReturn(1);
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(121L))
                .thenReturn(List.of(ledItem, charItem));
        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(501L, 502L))))
                .thenReturn(Map.of(
                        501L, new ProductSnapshot(501L, "Matrix 64x64 Pro", ProductType.LED, "t1", new BigDecimal("250000.00"), ProductStatus.PUBLISHED),
                        502L, new ProductSnapshot(502L, "Capybara", ProductType.CHARACTER, "t2", new BigDecimal("50000.00"), ProductStatus.PUBLISHED)
                ));
        when(ledInventoryService.findModelIdByLedProductId(501L)).thenReturn(Optional.of(1L));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(121L))
                .thenReturn(List.of(fulfillment));
        when(ownedCharacterRepository.revokeByCustomerIdAndOrderItemIds(eq(15L), eq(List.of(901L, 902L)), any(Instant.class)))
                .thenReturn(1);

        StaffOrderStatusResponse response = useCase.execute(
                "7", 121L, new UpdateStaffOrderStatusRequest("REFUND", "Khách từ chối nhận hàng"));

        assertThat(response.previousStatus()).isEqualTo(OrderStatus.DELIVERY_FAILED);
        assertThat(response.status()).isEqualTo(OrderStatus.REFUND);

        verify(ledInventoryService).restoreStocks(Map.of(1L, 1L));
        verify(orderItemFulfillmentRepository).deleteAll(List.of(fulfillment));
        verify(ledInstanceFulfillmentPort).releaseToStock(777L);
        verify(ownedCharacterRepository).revokeByCustomerIdAndOrderItemIds(eq(15L), eq(List.of(901L, 902L)), any(Instant.class));
        verify(orderDeliveryRepository).markReturnedOnRefund(eq(121L), eq("Khách từ chối nhận hàng"), any(Instant.class));
        verifyNoInteractions(paymentTransactionRepository);
    }

    @Test
    @DisplayName("COM-12: REFUND -> REFUNDED marks payment transaction refunded without double-restoring stock or LED instances")
    void execute_refundToRefunded_marksPaymentRefundedWithoutRestoringStockAgain() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity refundPendingOrder = sampleOrder(122L, OrderStatus.REFUND, OrderType.PHYSICAL);
        when(orderRepository.findById(122L)).thenReturn(Optional.of(refundPendingOrder));
        when(orderRepository.updateStatusIfCurrent(
                eq(122L), eq(OrderStatus.REFUND), eq(OrderStatus.REFUNDED), any(Instant.class)))
                .thenReturn(1);
        when(paymentTransactionRepository.markRefundedByOrderId(122L)).thenReturn(1);

        StaffOrderStatusResponse response = useCase.execute(
                "7", 122L, new UpdateStaffOrderStatusRequest("REFUNDED", "Đã chuyển khoản VCB 250.000đ"));

        assertThat(response.previousStatus()).isEqualTo(OrderStatus.REFUND);
        assertThat(response.status()).isEqualTo(OrderStatus.REFUNDED);

        verify(paymentTransactionRepository).markRefundedByOrderId(122L);
        verify(orderDeliveryRepository).markReturnedOnRefund(eq(122L), eq("Đã chuyển khoản VCB 250.000đ"), any(Instant.class));
        verifyNoInteractions(orderItemRepository, ledInventoryService, orderItemFulfillmentRepository, ledInstanceFulfillmentPort, ownedCharacterRepository);
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> PROCESSING is rejected when return inspection has not been confirmed yet")
    void execute_deliveryFailedToProcessing_withoutReturnInspection_throwsOrderStatusTransitionException() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(123L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity uninspectedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        uninspectedDelivery.setDeliveryStatus(DeliveryStatus.RETURNED);
        uninspectedDelivery.setDeliveryAttemptCount(1);

        when(orderRepository.findById(123L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(123L)).thenReturn(Optional.of(uninspectedDelivery));

        assertThatThrownBy(() -> useCase.execute("7", 123L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(OrderStatusTransitionException.class)
                .hasMessageContaining("Return inspection must be confirmed");
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> PROCESSING after damaged LED unlinked deducts replacement stock and enters PARTIALLY_FULFILLED")
    void execute_deliveryFailedToProcessing_afterDamagedDeviceUnlinked_deductsReplacementAndTransitionsPartiallyFulfilled() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(124L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity inspectedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        inspectedDelivery.setDeliveryStatus(DeliveryStatus.RETURNED);
        inspectedDelivery.setDeliveryAttemptCount(1);
        inspectedDelivery.setReturnInspectedAt(Instant.parse("2026-12-09T06:00:00Z"));

        OrderItemEntity ledItem = OrderItemEntity.create(failedOrder, 501L, 1, new BigDecimal("250000.00"));
        ledItem.setOrderItemId(910L);

        when(orderRepository.findById(124L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(124L)).thenReturn(Optional.of(inspectedDelivery));
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(124L)).thenReturn(List.of(ledItem));
        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(501L))))
                .thenReturn(Map.of(501L, new ProductSnapshot(501L, "Matrix 64x64", ProductType.LED, "t1", new BigDecimal("250000.00"), ProductStatus.PUBLISHED)));
        when(ledInventoryService.findModelIdByLedProductId(501L)).thenReturn(Optional.of(1L));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(124L)).thenReturn(List.of());
        when(ledInventoryService.deductStocksIfAvailable(Map.of(1L, 1L))).thenReturn(true);
        when(orderRepository.updateStatusIfCurrent(
                eq(124L), eq(OrderStatus.DELIVERY_FAILED), eq(OrderStatus.PARTIALLY_FULFILLED), any(Instant.class)))
                .thenReturn(1);

        StaffOrderStatusResponse response = useCase.execute("7", 124L, new UpdateStaffOrderStatusRequest("PROCESSING"));

        assertThat(response.previousStatus()).isEqualTo(OrderStatus.DELIVERY_FAILED);
        assertThat(response.status()).isEqualTo(OrderStatus.PARTIALLY_FULFILLED);
        verify(ledInventoryService).deductStocksIfAvailable(Map.of(1L, 1L));
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> PROCESSING after intact inspection moves RETURNED LEDs back to IN_TRANSIT without deducting stock")
    void execute_deliveryFailedToProcessing_afterIntactInspection_marksReturnedDevicesInTransit() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(125L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity inspectedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        inspectedDelivery.setDeliveryStatus(DeliveryStatus.RETURNED);
        inspectedDelivery.setDeliveryAttemptCount(1);
        inspectedDelivery.setReturnInspectedAt(Instant.parse("2026-12-09T06:00:00Z"));

        OrderItemEntity ledItem = OrderItemEntity.create(failedOrder, 501L, 1, new BigDecimal("250000.00"));
        ledItem.setOrderItemId(911L);
        OrderItemFulfillmentEntity intactFulfillment = OrderItemFulfillmentEntity.create(ledItem, 801L);

        when(orderRepository.findById(125L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(125L)).thenReturn(Optional.of(inspectedDelivery));
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(125L)).thenReturn(List.of(ledItem));
        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(501L))))
                .thenReturn(Map.of(501L, new ProductSnapshot(501L, "Matrix 64x64", ProductType.LED, "t1", new BigDecimal("250000.00"), ProductStatus.PUBLISHED)));
        when(ledInventoryService.findModelIdByLedProductId(501L)).thenReturn(Optional.of(1L));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(125L)).thenReturn(List.of(intactFulfillment));
        when(orderRepository.updateStatusIfCurrent(
                eq(125L), eq(OrderStatus.DELIVERY_FAILED), eq(OrderStatus.PROCESSING), any(Instant.class)))
                .thenReturn(1);

        StaffOrderStatusResponse response = useCase.execute("7", 125L, new UpdateStaffOrderStatusRequest("PROCESSING"));

        assertThat(response.status()).isEqualTo(OrderStatus.PROCESSING);
        verify(ledInstanceFulfillmentPort).markInTransitForRedelivery(List.of(801L));
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> REFUND after damaged device decommissioned does not restore stock for decommissioned units")
    void execute_deliveryFailedToRefund_afterInspectedDamagedDeviceUnlinked_onlyRestoresIntactRemainingUnits() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(126L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity inspectedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        inspectedDelivery.setDeliveryStatus(DeliveryStatus.RETURNED);
        inspectedDelivery.setReturnInspectedAt(Instant.parse("2026-12-09T06:00:00Z"));

        OrderItemEntity ledItem = OrderItemEntity.create(failedOrder, 501L, 2, new BigDecimal("250000.00"));
        ledItem.setOrderItemId(912L);
        // Only 1 intact unit remains linked; the other unit was already DECOMMISSIONED & unlinked during inspection
        OrderItemFulfillmentEntity remainingIntact = OrderItemFulfillmentEntity.create(ledItem, 802L);

        when(orderRepository.findById(126L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(126L)).thenReturn(Optional.of(inspectedDelivery));
        when(orderRepository.updateStatusIfCurrent(
                eq(126L), eq(OrderStatus.DELIVERY_FAILED), eq(OrderStatus.REFUND), any(Instant.class)))
                .thenReturn(1);
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(126L)).thenReturn(List.of(ledItem));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(126L)).thenReturn(List.of(remainingIntact));
        when(ledInstanceFulfillmentPort.findDevicesByInstanceIds(List.of(802L)))
                .thenReturn(List.of(new FulfillmentDeviceSnapshot(802L, 1L, "Matrix 64x64", "SN-802", "AA:BB", "RETURNED")));

        StaffOrderStatusResponse response = useCase.execute("7", 126L, new UpdateStaffOrderStatusRequest("REFUND", "Hoàn tiền sau kiểm tra"));

        assertThat(response.status()).isEqualTo(OrderStatus.REFUND);
        verify(ledInventoryService).restoreStocks(Map.of(1L, 1L));
        verify(ledInstanceFulfillmentPort).releaseToStock(802L);
        verify(ownedCharacterRepository).revokeByCustomerIdAndOrderItemIds(eq(15L), eq(List.of(912L)), any(Instant.class));
        verify(customerSubscriptionRepository).revokeByCustomerIdAndOrderItemIds(eq(15L), eq(List.of(912L)), any(Instant.class));
    }

    @Test
    @DisplayName("COM-12: DELIVERY_FAILED -> PROCESSING throws InsufficientStockException when no replacement stock exists")
    void execute_deliveryFailedToProcessing_insufficientReplacementStock_throwsInsufficientStockException() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ALLOWED_ROLES)).thenReturn(7L);

        OrderEntity failedOrder = sampleOrder(127L, OrderStatus.DELIVERY_FAILED, OrderType.PHYSICAL);
        OrderDeliveryEntity inspectedDelivery = OrderDeliveryEntity.createPending(
                failedOrder,
                new ResolvedShippingAddress(
                        10L, "Nguyen Van A", "0901234567", "123 Le Loi, Q1",
                        new BigDecimal("10.77"), new BigDecimal("106.70")
                )
        );
        inspectedDelivery.setReturnInspectedAt(Instant.parse("2026-12-09T06:00:00Z"));

        OrderItemEntity ledItem = OrderItemEntity.create(failedOrder, 501L, 1, new BigDecimal("250000.00"));
        when(orderRepository.findById(127L)).thenReturn(Optional.of(failedOrder));
        when(orderDeliveryRepository.findByOrder_OrderId(127L)).thenReturn(Optional.of(inspectedDelivery));
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(127L)).thenReturn(List.of(ledItem));
        when(productLookupService.findSnapshotsByIds(new LinkedHashSet<>(List.of(501L))))
                .thenReturn(Map.of(501L, new ProductSnapshot(501L, "Matrix 64x64", ProductType.LED, "t1", new BigDecimal("250000.00"), ProductStatus.PUBLISHED)));
        when(ledInventoryService.findModelIdByLedProductId(501L)).thenReturn(Optional.of(1L));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(127L)).thenReturn(List.of());
        when(ledInventoryService.deductStocksIfAvailable(Map.of(1L, 1L))).thenReturn(false);

        assertThatThrownBy(() -> useCase.execute("7", 127L, new UpdateStaffOrderStatusRequest("PROCESSING")))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Insufficient LED stock");
    }
}

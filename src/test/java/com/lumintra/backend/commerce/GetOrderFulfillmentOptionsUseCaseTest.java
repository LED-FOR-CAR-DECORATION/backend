package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.api.response.OrderFulfillmentOptionsResponse;
import com.lumintra.backend.commerce.api.response.OrderStatusCountsResponse;
import com.lumintra.backend.commerce.application.CountStaffOrdersByStatusUseCase;
import com.lumintra.backend.commerce.application.GetOrderFulfillmentOptionsUseCase;
import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemFulfillmentEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemFulfillmentRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderStatusCountRow;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.commerce.OrderNotFoundException;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetOrderFulfillmentOptionsUseCaseTest {

    private static final Set<String> ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    @Mock private InternalEmployeeAccessService internalEmployeeAccessService;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private OrderItemFulfillmentRepository orderItemFulfillmentRepository;
    @Mock private ProductLookupService productLookupService;
    @Mock private BundleLookupService bundleLookupService;
    @Mock private LedInstanceFulfillmentPort ledInstanceFulfillmentPort;

    @InjectMocks private GetOrderFulfillmentOptionsUseCase useCase;

    private static OrderItemEntity line(OrderEntity order, long id, long productId, int quantity) {
        OrderItemEntity item = OrderItemEntity.create(order, productId, quantity, new BigDecimal("100000.00"));
        item.setOrderItemId(id);
        return item;
    }

    private static ProductSnapshot product(long id, ProductType type) {
        return new ProductSnapshot(id, "P" + id, type, null, new BigDecimal("100000.00"), ProductStatus.PUBLISHED);
    }

    @Test
    @DisplayName("PERF-05 UTCID02 [N]: LED and bundle lines get requirements, linked devices and shared per-model candidates; digital lines are skipped")
    void execute_buildsOptionsPerHardwareLine() {
        OrderEntity order = OrderEntity.of(102L, 15L, 10L, new BigDecimal("300000.00"), BigDecimal.ZERO,
                new BigDecimal("300000.00"), OrderType.MIXED, OrderStatus.PARTIALLY_FULFILLED, null);
        OrderItemEntity ledLine = line(order, 501L, 11L, 2);
        OrderItemEntity bundleLine = line(order, 502L, 12L, 1);
        OrderItemEntity characterLine = line(order, 503L, 13L, 1);

        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ROLES)).thenReturn(7L);
        when(orderRepository.findById(102L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_OrderIdOrderByOrderItemIdAsc(102L))
                .thenReturn(List.of(ledLine, bundleLine, characterLine));
        when(productLookupService.findSnapshotsByIds(any())).thenReturn(Map.of(
                11L, product(11L, ProductType.LED),
                12L, product(12L, ProductType.BUNDLE),
                13L, product(13L, ProductType.CHARACTER)));
        when(bundleLookupService.findByProductId(12L)).thenReturn(Optional.of(new BundleSnapshot(
                1L, 12L, "Bundle", BigDecimal.TEN, "ACTIVE", null, null,
                List.of(new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.LED, 3L, null, 1),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 9L, 1)))));
        when(ledInstanceFulfillmentPort.findModelIdByProductId(11L)).thenReturn(Optional.of(3L));
        when(orderItemFulfillmentRepository.findAllByOrderItem_Order_OrderId(102L))
                .thenReturn(List.of(OrderItemFulfillmentEntity.create(ledLine, 900L)));
        when(ledInstanceFulfillmentPort.findDevicesByInstanceIds(Set.of(900L))).thenReturn(List.of(
                new FulfillmentDeviceSnapshot(900L, 3L, "Matrix", "SN-900", "AA", "IN_TRANSIT")));
        when(ledInstanceFulfillmentPort.findInStockDevices(3L, 50)).thenReturn(List.of(
                new FulfillmentDeviceSnapshot(901L, 3L, "Matrix", "SN-901", "AB", "IN_STOCK")));
        when(ledInstanceFulfillmentPort.countInStockDevices(3L)).thenReturn(40L);

        OrderFulfillmentOptionsResponse result = useCase.execute("7", 102L);

        assertThat(result.linkable()).isTrue();
        assertThat(result.orderRequiredCount()).isEqualTo(3);
        assertThat(result.orderLinkedCount()).isEqualTo(1);
        assertThat(result.items()).extracting(OrderFulfillmentOptionsResponse.ItemOptions::orderItemId)
                .containsExactly(501L, 502L);

        OrderFulfillmentOptionsResponse.ItemOptions led = result.items().getFirst();
        assertThat(led.requiredCount()).isEqualTo(2);
        assertThat(led.linkedCount()).isEqualTo(1);
        assertThat(led.linkedDevices().getFirst().orderItemId()).isEqualTo(501L);
        assertThat(led.inStockCandidates()).extracting(OrderFulfillmentOptionsResponse.Device::serialNumber)
                .containsExactly("SN-901");
        assertThat(led.inStockCount()).isEqualTo(40);

        OrderFulfillmentOptionsResponse.ItemOptions bundle = result.items().get(1);
        assertThat(bundle.modelIds()).containsExactly(3L);
        assertThat(bundle.linkedDevices()).isEmpty();
        // Model 3 is shared: candidates are loaded once.
        verify(ledInstanceFulfillmentPort).findInStockDevices(3L, 50);
    }

    @Test
    @DisplayName("PERF-05 UTCID03 [A]: unknown order returns 404 without touching the device module")
    void execute_unknownOrder_throwsNotFound() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ROLES)).thenReturn(7L);
        when(orderRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("7", 404L)).isInstanceOf(OrderNotFoundException.class);
        verify(ledInstanceFulfillmentPort, never()).findInStockDevices(anyLong(), anyInt());
    }

    @Test
    @DisplayName("PERF-02 UTCID04 [N]: status counts list every status with 0 for missing ones")
    void countByStatus_fillsMissingStatusesWithZero() {
        when(internalEmployeeAccessService.requireActiveEmployeeAccountId("7", ROLES)).thenReturn(7L);
        when(orderRepository.countStaffFulfillmentOrdersByStatus())
                .thenReturn(List.of(new OrderStatusCountRow(OrderStatus.SHIPPING, 4L)));

        OrderStatusCountsResponse counts = new CountStaffOrdersByStatusUseCase(internalEmployeeAccessService, orderRepository)
                .execute("7");

        assertThat(counts.counts()).hasSize(OrderStatus.values().length);
        assertThat(counts.total()).isEqualTo(4L);
        assertThat(counts.counts()).extracting(OrderStatusCountsResponse.StatusCount::status)
                .containsExactly(OrderStatus.values());
        assertThat(counts.counts()).filteredOn(c -> c.status() == OrderStatus.SHIPPING)
                .extracting(OrderStatusCountsResponse.StatusCount::count).containsExactly(4L);
        assertThat(counts.counts()).filteredOn(c -> c.status() == OrderStatus.PROCESSING)
                .extracting(OrderStatusCountsResponse.StatusCount::count).containsExactly(0L);
    }
}

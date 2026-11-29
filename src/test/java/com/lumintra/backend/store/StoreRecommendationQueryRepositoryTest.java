package com.lumintra.backend.store;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.NewLedArrivalRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.ProductSalesRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:store_rec_query_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@Import(StoreRecommendationQueryRepository.class)
class StoreRecommendationQueryRepositoryTest {

    @Autowired
    private StoreRecommendationQueryRepository queryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private LedModelRepository ledModelRepository;

    @Autowired
    private LedInstanceRepository ledInstanceRepository;

    @Test
    @DisplayName("Native SQL queries rank best sellers by valid completed sales, detect co-purchases, and rank new LED arrivals")
    void nativeQueriesExecuteCorrectlyOnPostgresDialect() {
        ProductEntity ledOld = productRepository.save(ProductEntity.create(
                "LED Old", ProductType.LED, new BigDecimal("190000"), "old", null, List.of(), ProductStatus.PUBLISHED, Set.of()));
        ProductEntity ledNew = productRepository.save(ProductEntity.create(
                "LED New", ProductType.LED, new BigDecimal("290000"), "new", null, List.of(), ProductStatus.PUBLISHED, Set.of()));
        ProductEntity charPopular = productRepository.save(ProductEntity.create(
                "Popular Char", ProductType.CHARACTER, new BigDecimal("50000"), "char", null, List.of(), ProductStatus.PUBLISHED, Set.of()));
        ProductEntity unpublished = productRepository.save(ProductEntity.create(
                "Hidden Char", ProductType.CHARACTER, new BigDecimal("50000"), "hidden", null, List.of(), ProductStatus.UNPUBLISHED, Set.of()));

        LedModelEntity oldModel = ledModelRepository.save(
                LedModelEntity.createLinked(ledOld.getProductId(), "LED Old", Map.of("resolution", "32x32"), 5L));
        LedModelEntity newModel = ledModelRepository.save(
                LedModelEntity.createLinked(ledNew.getProductId(), "LED New", Map.of("resolution", "64x64"), 10L));
        ledInstanceRepository.save(LedInstanceEntity.createInStock(
                oldModel.getModelId(), "SN-OLD-01", "AA:BB:CC:01:01:01", Instant.now().minus(10, ChronoUnit.DAYS)));
        ledInstanceRepository.save(LedInstanceEntity.createInStock(
                newModel.getModelId(), "SN-NEW-01", "AA:BB:CC:02:02:02", Instant.now()));

        // Valid COMPLETED order with ledNew (qty 3) + charPopular (qty 1)
        OrderEntity validOrder = OrderEntity.createPendingPayment(
                42L, null, new BigDecimal("920000"), BigDecimal.ZERO, new BigDecimal("920000"),
                OrderType.MIXED, Instant.now().plus(1, ChronoUnit.DAYS));
        validOrder.setStatus(OrderStatus.COMPLETED);
        validOrder = orderRepository.save(validOrder);
        orderItemRepository.save(OrderItemEntity.create(validOrder, ledNew.getProductId(), 3, new BigDecimal("290000")));
        orderItemRepository.save(OrderItemEntity.create(validOrder, charPopular.getProductId(), 1, new BigDecimal("50000")));

        // CANCELED order with ledOld (qty 50) -> must NOT count toward best sellers
        OrderEntity canceledOrder = OrderEntity.createPendingPayment(
                42L, null, new BigDecimal("9500000"), BigDecimal.ZERO, new BigDecimal("9500000"),
                OrderType.PHYSICAL, Instant.now().minus(1, ChronoUnit.DAYS));
        canceledOrder.setStatus(OrderStatus.CANCELED);
        canceledOrder = orderRepository.save(canceledOrder);
        orderItemRepository.save(OrderItemEntity.create(canceledOrder, ledOld.getProductId(), 50, new BigDecimal("190000")));

        // 1. Best sellers
        List<ProductSalesRow> bestSellers = queryRepository.findBestSellingPublishedProducts(8);
        assertThat(bestSellers).hasSize(3); // excludes unpublished
        assertThat(bestSellers.get(0).productId()).isEqualTo(ledNew.getProductId());
        assertThat(bestSellers.get(0).soldCount()).isEqualTo(3L);
        assertThat(bestSellers.get(1).productId()).isEqualTo(charPopular.getProductId());
        assertThat(bestSellers.get(1).soldCount()).isEqualTo(1L);
        assertThat(bestSellers.get(2).productId()).isEqualTo(ledOld.getProductId());
        assertThat(bestSellers.get(2).soldCount()).isEqualTo(0L);
        assertThat(bestSellers).noneMatch(r -> r.productId().equals(unpublished.getProductId()));

        // 2. Co-purchased counts
        Map<Long, Long> coPurchased = queryRepository.findCoPurchasedProductCounts(List.of(ledNew.getProductId()));
        assertThat(coPurchased).containsEntry(charPopular.getProductId(), 1L);

        // 3. New LED arrivals
        List<NewLedArrivalRow> newLeds = queryRepository.findNewLedArrivals(5);
        assertThat(newLeds).hasSize(2);
        assertThat(newLeds.get(0).productId()).isEqualTo(ledNew.getProductId());
        assertThat(newLeds.get(0).stockQuantity()).isEqualTo(10L);

        // 4. Customer profile
        var profile = queryRepository.loadCustomerRecommendationProfile(42L);
        assertThat(profile.customerId()).isEqualTo(42L);
        assertThat(profile.hasOwnedLedDevice()).isTrue();
        assertThat(profile.purchasedProductIds()).contains(ledNew.getProductId(), charPopular.getProductId());
        assertThat(profile.purchasedProductIds()).doesNotContain(ledOld.getProductId());
    }
}

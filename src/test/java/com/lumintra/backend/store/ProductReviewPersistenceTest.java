package com.lumintra.backend.store;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.infrastructure.persistence.PurchaseLookupServiceImpl;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.shared.exception.store.ProductNotFoundException;
import com.lumintra.backend.shared.exception.store.ProductNotPurchasedException;
import com.lumintra.backend.shared.exception.store.ProductReviewNotFoundException;
import com.lumintra.backend.store.api.request.SaveProductReviewRequest;
import com.lumintra.backend.store.application.ListProductReviewsUseCase;
import com.lumintra.backend.store.application.ManageMyProductReviewUseCase;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductReviewRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Who may review, one review per customer, and the public summary, against a real schema. */
@DataJpaTest(
        properties = {
                "spring.datasource.url=jdbc:h2:mem:product_review_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = ProductReviewPersistenceTest.Config.class)
class ProductReviewPersistenceTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {ProductEntity.class, OrderEntity.class})
    @EnableJpaRepositories(basePackageClasses = {ProductRepository.class, OrderItemRepository.class})
    static class Config {}

    private static final Long AN = 11L;
    private static final Long BINH = 12L;

    @Autowired EntityManager em;
    @Autowired ProductRepository products;
    @Autowired ProductReviewRepository reviews;
    @Autowired OrderItemRepository orderItems;

    private ManageMyProductReviewUseCase mine;
    private ListProductReviewsUseCase list;
    private Long productId;

    @BeforeEach
    void setUp() {
        CustomerLookupService customers = mock(CustomerLookupService.class);
        var an = new CustomerProfileSnapshot(AN, "Nguyễn Văn An", "0900000000", "an@example.com");
        when(customers.findProfileByCustomerId(AN)).thenReturn(Optional.of(an));
        when(customers.findProfilesByCustomerIds(any())).thenReturn(Map.of(AN, an));
        mine = new ManageMyProductReviewUseCase(products, reviews, new PurchaseLookupServiceImpl(orderItems), customers);
        list = new ListProductReviewsUseCase(products, reviews, customers);
        productId = product("LED 64x32", ProductStatus.PUBLISHED);
    }

    private Long product(String name, ProductStatus status) {
        ProductEntity product = ProductEntity.create(
                name, ProductType.LED, BigDecimal.TEN, null, null, null, status, null);
        em.persist(product);
        return product.getProductId();
    }

    private void order(Long customerId, Long orderedProductId, OrderStatus status) {
        OrderEntity order = OrderEntity.createPendingPayment(customerId, null, BigDecimal.TEN, BigDecimal.ZERO,
                BigDecimal.TEN, OrderType.PHYSICAL, Instant.now());
        order.setStatus(status);
        em.persist(order);
        em.persist(OrderItemEntity.create(order, orderedProductId, 1, BigDecimal.TEN));
        em.flush();
    }

    private static SaveProductReviewRequest review(int rating, String comment) {
        return new SaveProductReviewRequest(rating, comment);
    }

    @Test
    @DisplayName("N: A buyer reviews, then edits: still one review, with the comment trimmed")
    void save_thenEdit_keepsOneReview() {
        order(AN, productId, OrderStatus.COMPLETED);
        assertThat(mine.get(AN, productId).canReview()).isTrue();
        assertThat(mine.get(AN, productId).review()).isNull();

        mine.save(AN, productId, review(3, "  Tạm ổn  "));
        assertThat(mine.get(AN, productId).review().comment()).isEqualTo("Tạm ổn");
        mine.save(AN, productId, review(5, "   "));

        assertThat(reviews.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getRating()).isEqualTo(5);
            assertThat(saved.getComment()).isNull();
        });
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("A: An order that is not completed does not allow a review")
    void save_orderNotCompleted_refused(OrderStatus status) {
        order(AN, productId, status);
        assertThat(mine.get(AN, productId).canReview()).isFalse();
        assertThatThrownBy(() -> mine.save(AN, productId, review(5, null)))
                .isInstanceOf(ProductNotPurchasedException.class);
    }

    @Test
    @DisplayName("A: Buying another product, or somebody else buying this one, does not count")
    void save_notOwnPurchase_refused() {
        order(AN, product("LED 32x32", ProductStatus.PUBLISHED), OrderStatus.COMPLETED);
        order(BINH, productId, OrderStatus.COMPLETED);
        assertThatThrownBy(() -> mine.save(AN, productId, review(5, null)))
                .isInstanceOf(ProductNotPurchasedException.class);
    }

    @Test
    @DisplayName("N: Deleting removes only the caller's review")
    void delete_ownOnly() {
        order(AN, productId, OrderStatus.COMPLETED);
        mine.save(AN, productId, review(4, null));

        assertThatThrownBy(() -> mine.delete(BINH, productId)).isInstanceOf(ProductReviewNotFoundException.class);
        mine.delete(AN, productId);
        assertThat(reviews.findAll()).isEmpty();
    }

    @Test
    @DisplayName("N: The summary covers all reviews, the page only its own, and names are shortened")
    void list_summaryAndPage() {
        reviews.saveAndFlush(ProductReviewEntity.create(productId, BINH, 4, null));
        reviews.saveAndFlush(ProductReviewEntity.create(productId, 13L, 4, null));
        reviews.saveAndFlush(ProductReviewEntity.create(productId, AN, 5, "Sáng đẹp"));
        reviews.saveAndFlush(ProductReviewEntity.create(product("Khác", ProductStatus.PUBLISHED), AN, 1, null));

        var result = list.execute(productId, 0, 2);

        assertThat(result.data().averageRating()).isEqualTo(4.3);
        assertThat(result.data().reviewCount()).isEqualTo(3);
        assertThat(result.data().ratingCounts()).containsExactly(
                Map.entry(1, 0L), Map.entry(2, 0L), Map.entry(3, 0L), Map.entry(4, 2L), Map.entry(5, 1L));
        assertThat(result.page().getTotalPages()).isEqualTo(2);
        assertThat(result.data().reviews()).extracting("reviewerName").containsExactly("N. V. An", "Khách hàng");
    }

    @Test
    @DisplayName("B: Without reviews there is no average")
    void list_noReviews() {
        var data = list.execute(productId, 0, 5).data();
        assertThat(data.averageRating()).isNull();
        assertThat(data.reviewCount()).isZero();
        assertThat(data.reviews()).isEmpty();
    }

    @Test
    @DisplayName("A: Reviews of an unpublished or unknown product are not found")
    void list_hiddenProduct_notFound() {
        Long hidden = product("Ẩn", ProductStatus.UNPUBLISHED);
        assertThatThrownBy(() -> list.execute(hidden, 0, 5)).isInstanceOf(ProductNotFoundException.class);
        assertThatThrownBy(() -> mine.save(AN, 9999L, review(5, null))).isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    @DisplayName("A: The database refuses a second review by the same customer")
    void uniqueConstraint() {
        reviews.saveAndFlush(ProductReviewEntity.create(productId, AN, 4, null));
        assertThatThrownBy(() -> reviews.saveAndFlush(ProductReviewEntity.create(productId, AN, 5, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

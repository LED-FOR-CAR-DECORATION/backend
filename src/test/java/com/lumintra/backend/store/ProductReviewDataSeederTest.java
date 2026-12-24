package com.lumintra.backend.store;

import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.bootstrap.ProductReviewDataSeeder;
import com.lumintra.backend.store.infrastructure.bootstrap.StoreDataSeeder;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductReviewRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ProductReviewDataSeederTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductReviewRepository productReviewRepository;

    @Mock
    private CustomerLookupService customerLookupService;

    @InjectMocks
    private ProductReviewDataSeeder seeder;

    @Captor
    private ArgumentCaptor<ProductReviewEntity> reviewCaptor;

    @Test
    @DisplayName("N: Clean database seeds realistic reviews across all 21 catalog products with unique (productId, customerId) pairs")
    void run_cleanDatabase_seedsReviewsAcrossAllSeededProducts() {
        given(productReviewRepository.count()).willReturn(0L);
        given(customerLookupService.findProfileByEmail("minhanh.nguyen@gmail.com"))
                .willReturn(Optional.of(new CustomerProfileSnapshot(2L, "Nguyễn Minh Anh", "0902345678", "minhanh.nguyen@gmail.com")));
        given(customerLookupService.findProfileByEmail("quocbao.tran@gmail.com"))
                .willReturn(Optional.of(new CustomerProfileSnapshot(3L, "Trần Quốc Bảo", "0903456789", "quocbao.tran@gmail.com")));
        given(customerLookupService.findProfileByEmail("thaovy.le@gmail.com"))
                .willReturn(Optional.of(new CustomerProfileSnapshot(4L, "Lê Thảo Vy", "0904567890", "thaovy.le@gmail.com")));

        Map<String, ProductEntity> productsByName = new HashMap<>();
        AtomicLong productIdSeq = new AtomicLong(100L);
        List<String> allProductNames = List.of(
                StoreDataSeeder.PRODUCT_LED_PRO,
                StoreDataSeeder.PRODUCT_LED_COMPACT,
                StoreDataSeeder.PRODUCT_LED_MINI,
                StoreDataSeeder.PRODUCT_CHAR_01,
                StoreDataSeeder.PRODUCT_CHAR_02,
                StoreDataSeeder.PRODUCT_CHAR_03,
                StoreDataSeeder.PRODUCT_CHAR_04,
                StoreDataSeeder.PRODUCT_CHAR_05,
                StoreDataSeeder.PRODUCT_CHAR_06,
                StoreDataSeeder.PRODUCT_CHAR_07,
                StoreDataSeeder.PRODUCT_CHAR_08,
                StoreDataSeeder.PRODUCT_CHAR_09,
                StoreDataSeeder.PRODUCT_CHAR_10,
                StoreDataSeeder.PRODUCT_CHAR_11,
                StoreDataSeeder.PRODUCT_CHAR_12,
                StoreDataSeeder.PRODUCT_CHAR_13,
                StoreDataSeeder.PRODUCT_BUNDLE_STARTER,
                StoreDataSeeder.PRODUCT_BUNDLE_ANIME_TRIO,
                StoreDataSeeder.PRODUCT_SUB_STANDARD_30D,
                StoreDataSeeder.PRODUCT_SUB_PRO_30D,
                StoreDataSeeder.PRODUCT_SUB_ULTIMATE_LIFETIME
        );
        for (String name : allProductNames) {
            ProductEntity product = ProductEntity.create(
                    name, ProductType.LED, BigDecimal.TEN, "desc", "thumb", List.of(), ProductStatus.PUBLISHED, Set.of());
            ReflectionTestUtils.setField(product, "productId", productIdSeq.getAndIncrement());
            productsByName.put(name, product);
        }
        given(productRepository.findFirstByProductName(anyString()))
                .willAnswer(inv -> Optional.ofNullable(productsByName.get(inv.getArgument(0))));

        AtomicLong reviewIdSeq = new AtomicLong(1L);
        given(productReviewRepository.saveAndFlush(any(ProductReviewEntity.class))).willAnswer(inv -> {
            ProductReviewEntity review = inv.getArgument(0);
            ReflectionTestUtils.setField(review, "reviewId", reviewIdSeq.getAndIncrement());
            return review;
        });

        seeder.run(new DefaultApplicationArguments());

        verify(productReviewRepository, atLeastOnce()).saveAndFlush(reviewCaptor.capture());
        List<ProductReviewEntity> savedReviews = reviewCaptor.getAllValues();

        // Every one of the 21 catalog products receives at least 2 reviews
        Set<Long> reviewedProducts = new HashSet<>();
        Set<String> uniquePairs = new HashSet<>();
        for (ProductReviewEntity review : savedReviews) {
            reviewedProducts.add(review.getProductId());
            assertThat(uniquePairs.add(review.getProductId() + ":" + review.getCustomerId()))
                    .as("Duplicate review for product %s and customer %s", review.getProductId(), review.getCustomerId())
                    .isTrue();
            assertThat(review.getRating())
                    .isBetween(ProductReviewEntity.MIN_RATING, ProductReviewEntity.MAX_RATING);
            assertThat(review.getComment()).isNotBlank();
            assertThat(review.getComment().length()).isLessThanOrEqualTo(ProductReviewEntity.MAX_COMMENT_LENGTH);
            assertThat(review.getCustomerId()).isIn(2L, 3L, 4L);
        }
        assertThat(reviewedProducts).hasSize(21);
        assertThat(savedReviews.size()).isGreaterThanOrEqualTo(50);

        verify(productReviewRepository, atLeastOnce()).updateTimestampsForSeed(anyLong(), any(Instant.class));
    }

    @Test
    @DisplayName("N: Skips idempotently when product reviews already exist")
    void run_existingReviews_skipsWrites() {
        given(productReviewRepository.count()).willReturn(12L);

        seeder.run(new DefaultApplicationArguments());

        verify(productReviewRepository, never()).saveAndFlush(any());
        verifyNoInteractions(productRepository, customerLookupService);
    }

    @Test
    @DisplayName("B: Skips gracefully when no customers exist in database")
    void run_noCustomers_skipsWrites() {
        given(productReviewRepository.count()).willReturn(0L);
        given(customerLookupService.findProfileByEmail(anyString())).willReturn(Optional.empty());
        given(customerLookupService.findFirstProfile()).willReturn(Optional.empty());

        seeder.run(new DefaultApplicationArguments());

        verify(productReviewRepository, never()).saveAndFlush(any());
        verifyNoInteractions(productRepository);
    }
}

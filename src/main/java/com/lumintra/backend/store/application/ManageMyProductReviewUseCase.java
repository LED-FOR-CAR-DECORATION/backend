package com.lumintra.backend.store.application;

import com.lumintra.backend.commerce.domain.service.PurchaseLookupService;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.shared.exception.store.ProductNotFoundException;
import com.lumintra.backend.shared.exception.store.ProductNotPurchasedException;
import com.lumintra.backend.shared.exception.store.ProductReviewNotFoundException;
import com.lumintra.backend.store.api.request.SaveProductReviewRequest;
import com.lumintra.backend.store.api.response.MyProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewResponse;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductReviewRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * A customer reads, writes and removes their own review of a product. A first review needs a completed purchase;
 * an existing one stays editable.
 */
@Service
@RequiredArgsConstructor
public class ManageMyProductReviewUseCase {

    private static final Logger log = LoggerFactory.getLogger(ManageMyProductReviewUseCase.class);

    private final ProductRepository productRepository;
    private final ProductReviewRepository reviewRepository;
    private final PurchaseLookupService purchaseLookupService;
    private final CustomerLookupService customerLookupService;

    @Transactional(readOnly = true)
    public MyProductReviewResponse get(Long customerId, Long productId) {
        requireViewableProduct(productId);
        Optional<ProductReviewEntity> review = reviewRepository.findByProductIdAndCustomerId(productId, customerId);
        boolean canReview = review.isPresent() || purchaseLookupService.hasCompletedPurchase(customerId, productId);
        return new MyProductReviewResponse(canReview, review.map(this::toResponse).orElse(null));
    }

    @Transactional
    public ProductReviewResponse save(Long customerId, Long productId, SaveProductReviewRequest request) {
        requireViewableProduct(productId);
        ProductReviewEntity review = reviewRepository.findByProductIdAndCustomerId(productId, customerId).orElse(null);
        if (review == null) {
            if (!purchaseLookupService.hasCompletedPurchase(customerId, productId)) {
                throw new ProductNotPurchasedException();
            }
            review = ProductReviewEntity.create(productId, customerId, request.rating(), request.comment());
        } else {
            review.edit(request.rating(), request.comment());
        }
        ProductReviewEntity saved = reviewRepository.saveAndFlush(review);
        log.info("Product review saved [reviewId={}] [productId={}] [customerId={}] [rating={}]",
                saved.getReviewId(), productId, customerId, saved.getRating());
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long customerId, Long productId) {
        ProductReviewEntity review = reviewRepository.findByProductIdAndCustomerId(productId, customerId)
                .orElseThrow(ProductReviewNotFoundException::new);
        reviewRepository.delete(review);
        log.info("Product review deleted [reviewId={}] [productId={}] [customerId={}]",
                review.getReviewId(), productId, customerId);
    }

    private void requireViewableProduct(Long productId) {
        productRepository.findById(productId)
                .filter(ProductEntity::isPubliclyViewable)
                .orElseThrow(ProductNotFoundException::new);
    }

    private ProductReviewResponse toResponse(ProductReviewEntity review) {
        return ListProductReviewsUseCase.toResponse(
                review, customerLookupService.findProfileByCustomerId(review.getCustomerId()).orElse(null));
    }
}

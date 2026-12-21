package com.lumintra.backend.store.application;

import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.shared.exception.store.ProductNotFoundException;
import com.lumintra.backend.store.api.response.ProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewsResponse;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRatingCountRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Public rating summary and reviews of a product. */
@Service
@RequiredArgsConstructor
public class ListProductReviewsUseCase {

    private static final String ANONYMOUS_NAME = "Khách hàng";

    private final ProductRepository productRepository;
    private final ProductReviewRepository reviewRepository;
    private final CustomerLookupService customerLookupService;

    public record Result(ProductReviewsResponse data, Page<?> page) {}

    @Transactional(readOnly = true)
    public Result execute(Long productId, int page, int size) {
        productRepository.findById(productId)
                .filter(ProductEntity::isPubliclyViewable)
                .orElseThrow(ProductNotFoundException::new);

        Page<ProductReviewEntity> reviews = reviewRepository.findByProductIdOrderByCreatedAtDescReviewIdDesc(
                productId, PageRequest.of(page, size));
        Map<Long, CustomerProfileSnapshot> customers = reviews.isEmpty()
                ? Map.of()
                : customerLookupService.findProfilesByCustomerIds(
                        reviews.stream().map(ProductReviewEntity::getCustomerId).toList());
        List<ProductReviewResponse> items = reviews.stream()
                .map(review -> toResponse(review, customers.get(review.getCustomerId())))
                .toList();

        Map<Integer, Long> ratingCounts = new TreeMap<>();
        for (int stars = ProductReviewEntity.MIN_RATING; stars <= ProductReviewEntity.MAX_RATING; stars++) {
            ratingCounts.put(stars, 0L);
        }
        long total = 0;
        long starSum = 0;
        for (ProductRatingCountRow row : reviewRepository.countByRating(productId)) {
            ratingCounts.put(row.rating(), row.count());
            total += row.count();
            starSum += row.rating() * row.count();
        }
        Double average = total == 0 ? null : Math.round(starSum * 10.0 / total) / 10.0;
        return new Result(new ProductReviewsResponse(average, total, ratingCounts, items), reviews);
    }

    static ProductReviewResponse toResponse(ProductReviewEntity review, CustomerProfileSnapshot customer) {
        return new ProductReviewResponse(
                review.getReviewId(),
                publicName(customer == null ? null : customer.fullName()),
                review.getRating(),
                review.getComment(),
                review.getCreatedAt(),
                review.getUpdatedAt());
    }

    /** "Nguyễn Văn An" becomes "N. V. An": reviews are public, full names are not. */
    static String publicName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return ANONYMOUS_NAME;
        }
        String[] words = fullName.strip().split("\\s+");
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < words.length - 1; i++) {
            name.appendCodePoint(Character.toUpperCase(words[i].codePointAt(0))).append(". ");
        }
        return name.append(words[words.length - 1]).toString();
    }
}

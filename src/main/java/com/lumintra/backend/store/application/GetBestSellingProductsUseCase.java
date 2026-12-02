package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheNames;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.ProductSalesRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetBestSellingProductsUseCase {

    public static final int DEFAULT_LIMIT = 8;
    public static final int MAX_LIMIT = 20;

    private final StoreRecommendationQueryRepository recommendationQueryRepository;
    private final ProductRepository productRepository;
    private final SubscriptionDetailRepository subscriptionDetailRepository;
    private final ProductMapper productMapper;

    @Transactional(readOnly = true)
    @Cacheable(
            cacheNames = StoreCacheNames.RECOMMENDATIONS,
            key = "'best-sellers:' + (#limit == null ? 8 : T(java.lang.Math).min(20, T(java.lang.Math).max(1, #limit)))"
    )
    public List<RecommendedProductResponse> execute(Integer limit) {
        int effectiveLimit = normalizeLimit(limit);
        List<ProductSalesRow> rows = recommendationQueryRepository.findBestSellingPublishedProducts(effectiveLimit);
        if (rows.isEmpty()) {
            return List.of();
        }

        List<Long> productIds = rows.stream().map(ProductSalesRow::productId).toList();
        Map<Long, ProductEntity> productsById = productRepository.findAllWithTagsByProductIdIn(productIds).stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity(), (a, b) -> a));

        List<Long> subProductIds = productsById.values().stream()
                .filter(p -> p.getProductType() == ProductType.SUBSCRIPTION)
                .map(ProductEntity::getProductId)
                .toList();
        Map<Long, SubscriptionDetailEntity> subscriptionsByProductId = subProductIds.isEmpty()
                ? Collections.emptyMap()
                : subscriptionDetailRepository.findByProductIdIn(subProductIds).stream()
                        .collect(Collectors.toMap(SubscriptionDetailEntity::getProductId, Function.identity(), (a, b) -> a));

        Map<Long, Long> stockByProductId = recommendationQueryRepository.findPublishedHardwareStockByProductId();

        List<RecommendedProductResponse> result = new ArrayList<>(rows.size());
        int rank = 1;
        for (ProductSalesRow row : rows) {
            ProductEntity product = productsById.get(row.productId());
            if (product == null) {
                continue;
            }
            String reason = row.soldCount() > 0
                    ? "Top #" + rank + " bán chạy"
                    : "Sản phẩm nổi bật";
            result.add(productMapper.toRecommendedProductResponse(
                    product,
                    row.soldCount(),
                    stockByProductId != null ? stockByProductId.get(product.getProductId()) : null,
                    rank,
                    reason,
                    null,
                    null,
                    subscriptionsByProductId.get(product.getProductId())
            ));
            rank++;
        }
        return result;
    }

    private static int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(MAX_LIMIT, limit));
    }
}

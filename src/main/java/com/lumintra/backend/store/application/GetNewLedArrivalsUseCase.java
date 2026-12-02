package com.lumintra.backend.store.application;

import com.lumintra.backend.device.domain.model.LedModelSnapshot;
import com.lumintra.backend.device.domain.service.LedModelLookupService;
import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheNames;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.NewLedArrivalRow;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetNewLedArrivalsUseCase {

    public static final int DEFAULT_LIMIT = 5;
    public static final int MAX_LIMIT = 10;

    private final StoreRecommendationQueryRepository recommendationQueryRepository;
    private final ProductRepository productRepository;
    private final LedModelLookupService ledModelLookupService;
    private final ProductMapper productMapper;

    @Transactional(readOnly = true)
    @Cacheable(
            cacheNames = StoreCacheNames.RECOMMENDATIONS,
            key = "'new-led-arrivals:' + (#limit == null ? 5 : T(java.lang.Math).min(10, T(java.lang.Math).max(1, #limit)))"
    )
    public List<RecommendedProductResponse> execute(Integer limit) {
        int effectiveLimit = normalizeLimit(limit);
        List<NewLedArrivalRow> rows = recommendationQueryRepository.findNewLedArrivals(effectiveLimit);
        if (rows.isEmpty()) {
            return List.of();
        }

        List<Long> productIds = rows.stream().map(NewLedArrivalRow::productId).toList();
        List<Long> modelIds = rows.stream().map(NewLedArrivalRow::modelId).toList();

        Map<Long, ProductEntity> productsById = productRepository.findAllWithTagsByProductIdIn(productIds).stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity(), (a, b) -> a));
        Map<Long, LedModelSnapshot> ledModelsById = ledModelLookupService.findByModelIds(modelIds);
        Map<Long, Long> salesCounts = recommendationQueryRepository.findAllPublishedSalesCounts();

        List<RecommendedProductResponse> result = new ArrayList<>(rows.size());
        for (NewLedArrivalRow row : rows) {
            ProductEntity product = productsById.get(row.productId());
            if (product == null) {
                continue;
            }
            LedModelSnapshot ledModel = ledModelsById.get(row.modelId());
            long soldCount = salesCounts.getOrDefault(product.getProductId(), 0L);
            String reason = row.stockQuantity() > 0 ? "Mẫu LED mới nhập kho" : "Mẫu LED mới";
            long stockQuantity = (ledModel != null && ledModel.stockQuantity() != null)
                    ? Math.max(0L, ledModel.stockQuantity())
                    : Math.max(0L, row.stockQuantity());
            result.add(productMapper.toRecommendedProductResponse(
                    product,
                    soldCount,
                    stockQuantity,
                    null,
                    reason,
                    row.latestStockedAt(),
                    ledModel,
                    null
            ));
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

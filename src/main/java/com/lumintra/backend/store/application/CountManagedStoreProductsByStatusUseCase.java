package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.response.ProductStatusCountsResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductStatusCountRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** PERF-15: tab counts of the management listing in one grouped query (every status, 0 when empty). */
@Service
@RequiredArgsConstructor
public class CountManagedStoreProductsByStatusUseCase {

    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public ProductStatusCountsResponse execute(ProductType productType) {
        Set<ProductType> scope = productType == null ? EnumSet.allOf(ProductType.class) : EnumSet.of(productType);
        Map<ProductStatus, Long> totals = new EnumMap<>(ProductStatus.class);
        for (ProductStatusCountRow row : productRepository.countByStatusForTypes(scope)) {
            totals.put(row.status(), row.total());
        }
        List<ProductStatusCountsResponse.StatusCount> counts = Arrays.stream(ProductStatus.values())
                .map(status -> new ProductStatusCountsResponse.StatusCount(status, totals.getOrDefault(status, 0L)))
                .toList();
        long total = counts.stream().mapToLong(ProductStatusCountsResponse.StatusCount::count).sum();
        return new ProductStatusCountsResponse(total, counts);
    }
}

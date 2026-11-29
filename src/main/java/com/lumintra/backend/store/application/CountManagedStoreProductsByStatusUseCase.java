package com.lumintra.backend.store.application;

import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductStatusCountRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** PERF-15: tab counts of the management listing in one grouped query (every status, 0 when empty). */
@Service
@RequiredArgsConstructor
public class CountManagedStoreProductsByStatusUseCase {

    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public Map<ProductStatus, Long> execute(ProductType productType) {
        Set<ProductType> scope = productType == null ? EnumSet.allOf(ProductType.class) : EnumSet.of(productType);
        Map<ProductStatus, Long> counts = new LinkedHashMap<>();
        for (ProductStatus status : ProductStatus.values()) {
            counts.put(status, 0L);
        }
        for (ProductStatusCountRow row : productRepository.countByStatusForTypes(scope)) {
            counts.put(row.status(), row.total());
        }
        return counts;
    }
}

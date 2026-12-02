package com.lumintra.backend.device.domain.service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface LedStockLookupService {

    Optional<Long> findStockByModelId(Long modelId);

    default Optional<Long> findStockByProductId(Long productId) {
        return findStockByModelId(productId);
    }

    default Optional<Long> findModelIdByProductId(Long productId) {
        return Optional.empty();
    }

    Map<Long, Long> findStocksByModelIds(Collection<Long> modelIds);
}

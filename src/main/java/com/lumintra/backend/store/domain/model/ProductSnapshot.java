package com.lumintra.backend.store.domain.model;

import java.math.BigDecimal;

public record ProductSnapshot(
        Long productId,
        String productName,
        ProductType productType,
        String thumbnailUrl,
        BigDecimal basePrice,
        ProductStatus status,
        String rejectionReason
) {
    public ProductSnapshot(
            Long productId,
            String productName,
            ProductType productType,
            String thumbnailUrl,
            BigDecimal basePrice,
            ProductStatus status) {
        this(productId, productName, productType, thumbnailUrl, basePrice, status, null);
    }
}

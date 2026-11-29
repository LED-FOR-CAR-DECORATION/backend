package com.lumintra.backend.store.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

public record ManagedBundleResponse(
        Long bundleId,
        Long productId,
        String bundleName,
        String description,
        BigDecimal originalPrice,
        BigDecimal bundlePrice,
        String status,
        long itemCount,
        @Schema(description = "PERF-15: thumbnail of the linked store product", nullable = true) String thumbnailUrl,
        @Schema(description = "PERF-15: last update of the linked store product (its creation time if never updated)", nullable = true) Instant updatedAt) {

    public ManagedBundleResponse(
            Long bundleId,
            Long productId,
            String bundleName,
            String description,
            BigDecimal originalPrice,
            BigDecimal bundlePrice,
            String status,
            long itemCount) {
        this(bundleId, productId, bundleName, description, originalPrice, bundlePrice, status, itemCount, null, null);
    }
}

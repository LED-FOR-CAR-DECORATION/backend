package com.lumintra.backend.store.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BundleSnapshot(
        Long bundleId,
        Long productId,
        String bundleName,
        BigDecimal originalPrice,
        BigDecimal bundlePrice,
        String status,
        Instant startAt,
        Instant endAt,
        List<BundleItemSnapshot> items
) {
    public BundleSnapshot(
            Long bundleId,
            Long productId,
            String bundleName,
            BigDecimal bundlePrice,
            String status,
            Instant startAt,
            Instant endAt,
            List<BundleItemSnapshot> items
    ) {
        this(bundleId, productId, bundleName, null, bundlePrice, status, startAt, endAt, items);
    }

    public record BundleItemSnapshot(
            Long bundleItemId,
            BundleItemType itemType,
            Long modelId,
            Long versionId,
            int quantity,
            BigDecimal unitPrice
    ) {
        public BundleItemSnapshot(
                Long bundleItemId,
                BundleItemType itemType,
                Long modelId,
                Long versionId,
                int quantity
        ) {
            this(bundleItemId, itemType, modelId, versionId, quantity, null);
        }
    }
}

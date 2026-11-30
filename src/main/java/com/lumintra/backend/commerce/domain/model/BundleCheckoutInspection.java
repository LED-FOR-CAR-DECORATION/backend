package com.lumintra.backend.commerce.domain.model;

import java.util.Map;
import java.util.Set;

public record BundleCheckoutInspection(
        boolean available,
        String unavailableReason,
        boolean containsPhysicalLed,
        Map<Long, Long> requiredLedStocksByModelId,
        Set<Long> unownedCharacterVersionIds
) {
    public BundleCheckoutInspection(
            boolean available,
            String unavailableReason,
            boolean containsPhysicalLed,
            Map<Long, Long> requiredLedStocksByModelId
    ) {
        this(available, unavailableReason, containsPhysicalLed, requiredLedStocksByModelId, Set.of());
    }

    public static BundleCheckoutInspection unavailable(String reason) {
        return new BundleCheckoutInspection(false, reason, false, Map.of(), Set.of());
    }

    public static BundleCheckoutInspection valid(boolean containsPhysicalLed, Map<Long, Long> requiredLedStocksByModelId) {
        return new BundleCheckoutInspection(true, null, containsPhysicalLed, requiredLedStocksByModelId, Set.of());
    }

    public static BundleCheckoutInspection valid(
            boolean containsPhysicalLed,
            Map<Long, Long> requiredLedStocksByModelId,
            Set<Long> unownedCharacterVersionIds) {
        return new BundleCheckoutInspection(
                true,
                null,
                containsPhysicalLed,
                requiredLedStocksByModelId,
                unownedCharacterVersionIds != null ? Set.copyOf(unownedCharacterVersionIds) : Set.of()
        );
    }
}

package com.lumintra.backend.store.api.response;

import com.lumintra.backend.store.domain.model.MemberTier;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.lumintra.backend.store.domain.model.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

public record ManagedSubscriptionResponse(
        Long subscriptionDetailId,
        Long productId,
        String planCode,
        String planName,
        BigDecimal basePrice,
        @JsonProperty("isLifetime") boolean lifetime,
        Integer durationDays,
        boolean allAccessCharacters,
        int maxCommissionRevisions,
        int maxMobileProfiles,
        int maxDiyDesigns,
        ProductStatus status,
        Instant createdAt,
        @Schema(description = "PERF-15: thumbnail of the linked store product", nullable = true) String thumbnailUrl,
        @Schema(description = "PERF-15: last update of the linked store product (its creation time if never updated)", nullable = true) Instant updatedAt,
        @Schema(description = "Plan validity in seconds (null for lifetime plans)", nullable = true) Long durationSeconds,
        @Schema(description = "Tier chosen by the manager; null when derived from benefits", nullable = true) MemberTier memberTier) {

    public ManagedSubscriptionResponse {
        if (durationSeconds == null && !lifetime && durationDays != null) {
            durationSeconds = durationDays * 86_400L;
        }
    }

    /** JPQL projection. */
    public ManagedSubscriptionResponse(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            BigDecimal basePrice,
            boolean lifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            ProductStatus status,
            Instant createdAt,
            String thumbnailUrl,
            Instant updatedAt,
            Long durationSeconds) {
        this(subscriptionDetailId, productId, planCode, planName, basePrice, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, status, createdAt,
                thumbnailUrl, updatedAt, durationSeconds, null);
    }

    /** Older callers without durationSeconds. */
    public ManagedSubscriptionResponse(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            BigDecimal basePrice,
            boolean lifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            ProductStatus status,
            Instant createdAt,
            String thumbnailUrl,
            Instant updatedAt) {
        this(subscriptionDetailId, productId, planCode, planName, basePrice, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, status, createdAt,
                thumbnailUrl, updatedAt, null);
    }

    public ManagedSubscriptionResponse(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            BigDecimal basePrice,
            boolean lifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            ProductStatus status,
            Instant createdAt) {
        this(subscriptionDetailId, productId, planCode, planName, basePrice, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, 3, status, createdAt, null, null);
    }

    public ManagedSubscriptionResponse(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            BigDecimal basePrice,
            boolean lifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            ProductStatus status,
            Instant createdAt) {
        this(subscriptionDetailId, productId, planCode, planName, basePrice, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, status, createdAt, null, null);
    }

    public ManagedSubscriptionResponse(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            BigDecimal basePrice,
            boolean lifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            ProductStatus status,
            Instant createdAt) {
        this(
                subscriptionDetailId,
                productId,
                planCode,
                planName,
                basePrice,
                lifetime,
                durationDays,
                allAccessCharacters,
                maxCommissionRevisions,
                3,
                3,
                status,
                createdAt);
    }
}

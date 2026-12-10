package com.lumintra.backend.store.api.response;

import com.lumintra.backend.store.domain.model.MemberTier;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.lumintra.backend.store.domain.model.ProductStatus;

import java.math.BigDecimal;
import java.time.Instant;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record CreatedSubscriptionResponse(
        Long subscriptionDetailId,
        Long productId,
        String planCode,
        String planName,
        BigDecimal basePrice,
        String description,
        String thumbnailUrl,
        @JsonProperty("isLifetime") boolean lifetime,
        Integer durationDays,
        boolean allAccessCharacters,
        int maxCommissionRevisions,
        int maxMobileProfiles,
        int maxDiyDesigns,
        ProductStatus status,
        Instant createdAt,
        List<Long> tagIds,
        @Schema(description = "Plan validity in seconds (null for lifetime plans)", nullable = true)
        Long durationSeconds,
        @Schema(description = "Tier chosen by the manager; null when derived from benefits", nullable = true)
        MemberTier memberTier) {}

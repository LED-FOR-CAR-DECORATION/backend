package com.lumintra.backend.commerce.api.response;

import com.lumintra.backend.store.domain.model.MemberTier;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Aggregated subscription entitlements, active plans, and history for the authenticated customer")
public record CustomerSubscriptionBenefitsResponse(
        @Schema(description = "Whether the customer currently has at least one active, non-expired subscription", example = "true")
        boolean hasActiveSubscription,

        @Schema(description = "Deprecated: always false; all-character-access plans have been retired", example = "false")
        boolean allAccessCharacters,

        @Schema(description = "Default mobile text-profile limit for free accounts", example = "3")
        int defaultMobileProfiles,

        @Schema(description = "Effective maximum mobile text-profile limit currently granted", example = "10")
        int maxMobileProfiles,

        @Schema(description = "Default mobile DIY pixel-art design limit for free accounts", example = "3")
        int defaultDiyDesigns,

        @Schema(description = "Effective maximum mobile DIY pixel-art design limit currently granted", example = "10")
        int maxDiyDesigns,

        @Schema(description = "Default base free commission revisions for a standard commission tier", example = "1")
        int defaultCommissionRevisions,

        @Schema(description = "Effective minimum free commission revisions per request (default base + active subscription bonus)", example = "6")
        int maxCommissionRevisions,

        @Schema(description = "Deprecated upgrade credit field (always 0.00)", example = "0.00")
        BigDecimal upgradeCreditAvailable,

        @Schema(description = "Currently active, non-expired subscription plans owned by the customer")
        List<CustomerActiveSubscriptionResponse> activeSubscriptions,

        @Schema(description = "Expired or inactive historical subscription records owned by the customer")
        List<SubscriptionHistoryItem> subscriptionHistory
) {
    @Schema(description = "Expired or inactive customer subscription record")
    public record SubscriptionHistoryItem(
            Long subscriptionId,
            Long productId,
            Long orderId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            String status,
            Instant activatedAt,
            Instant expiresAt,
            BigDecimal paidPrice,
            Long durationSeconds,
            MemberTier memberTier
    ) {
        public SubscriptionHistoryItem(
                Long subscriptionId,
                Long productId,
                Long orderId,
                String planCode,
                String planName,
                boolean isLifetime,
                Integer durationDays,
                boolean allAccessCharacters,
                int maxCommissionRevisions,
                int maxMobileProfiles,
                int maxDiyDesigns,
                String status,
                Instant activatedAt,
                Instant expiresAt,
                BigDecimal paidPrice,
                Long durationSeconds) {
            this(subscriptionId, productId, orderId, planCode, planName, isLifetime, durationDays,
                    allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, status,
                    activatedAt, expiresAt, paidPrice, durationSeconds, null);
        }

        /** Form without durationSeconds; derives it from whole days. */
        public SubscriptionHistoryItem(
                Long subscriptionId,
                Long productId,
                Long orderId,
                String planCode,
                String planName,
                boolean isLifetime,
                Integer durationDays,
                boolean allAccessCharacters,
                int maxCommissionRevisions,
                int maxMobileProfiles,
                int maxDiyDesigns,
                String status,
                Instant activatedAt,
                Instant expiresAt,
                BigDecimal paidPrice) {
            this(subscriptionId, productId, orderId, planCode, planName, isLifetime, durationDays,
                    allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, status,
                    activatedAt, expiresAt, paidPrice, durationDays != null ? durationDays * 86_400L : null);
        }
    }
}

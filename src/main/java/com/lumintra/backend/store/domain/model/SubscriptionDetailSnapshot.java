package com.lumintra.backend.store.domain.model;

public record SubscriptionDetailSnapshot(
        Long productId,
        String planCode,
        String planName,
        boolean isLifetime,
        Integer durationDays,
        boolean allAccessCharacters,
        int maxCommissionRevisions,
        int maxMobileProfiles,
        int maxDiyDesigns,
        Long durationSeconds,
        MemberTier memberTier
) {
    public SubscriptionDetailSnapshot(
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            Long durationSeconds) {
        this(productId, planCode, planName, isLifetime, durationDays, allAccessCharacters,
                maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, durationSeconds, null);
    }

    public SubscriptionDetailSnapshot(
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns) {
        this(productId, planCode, planName, isLifetime, durationDays, allAccessCharacters,
                maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, null);
    }

    /** Validity in seconds; derived from {@code durationDays} when {@code durationSeconds} is absent. */
    public Long effectiveDurationSeconds() {
        if (durationSeconds != null) {
            return durationSeconds;
        }
        return durationDays != null ? durationDays * 86_400L : null;
    }

    public SubscriptionDetailSnapshot(
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles) {
        this(
                productId,
                planCode,
                planName,
                isLifetime,
                durationDays,
                allAccessCharacters,
                maxCommissionRevisions,
                maxMobileProfiles,
                3);
    }
}

package com.lumintra.backend.commerce.domain.service;

public interface CustomerSubscriptionBonusLookupService {

    /**
     * Returns the highest per-commission bonus free revision count across all active,
     * non-expired subscriptions owned by the given customer (0 if none).
     * Added on top of the selected commission tier's base free revisions.
     */
    int findMaxFreeCommissionRevisions(Long customerId);
}

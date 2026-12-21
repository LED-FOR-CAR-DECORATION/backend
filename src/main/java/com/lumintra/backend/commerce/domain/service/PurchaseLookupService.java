package com.lumintra.backend.commerce.domain.service;

/** Read-only commerce boundary: what a customer has actually bought. */
public interface PurchaseLookupService {

    /** True when the customer has a COMPLETED order with this exact product as a line item. */
    boolean hasCompletedPurchase(Long customerId, Long productId);
}

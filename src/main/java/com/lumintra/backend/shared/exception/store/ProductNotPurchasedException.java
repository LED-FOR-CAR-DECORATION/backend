package com.lumintra.backend.shared.exception.store;

public class ProductNotPurchasedException extends RuntimeException {
    public ProductNotPurchasedException() {
        super("Only customers with a completed order for this product can review it.");
    }
}

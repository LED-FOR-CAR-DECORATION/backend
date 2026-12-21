package com.lumintra.backend.shared.exception.store;

public class ProductReviewNotFoundException extends RuntimeException {
    public ProductReviewNotFoundException() {
        super("Product review not found.");
    }
}

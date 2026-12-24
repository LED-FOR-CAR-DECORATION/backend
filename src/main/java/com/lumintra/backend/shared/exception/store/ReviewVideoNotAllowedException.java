package com.lumintra.backend.shared.exception.store;

public class ReviewVideoNotAllowedException extends RuntimeException {
    public ReviewVideoNotAllowedException() {
        super("Only LED products can have a review video.");
    }
}

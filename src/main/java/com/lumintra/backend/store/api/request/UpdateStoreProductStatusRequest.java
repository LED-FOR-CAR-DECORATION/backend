package com.lumintra.backend.store.api.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.lumintra.backend.store.domain.model.ProductStatus;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateStoreProductStatusRequest(
        @NotNull Status status,
        @Size(max = 1000) String rejectionReason) {
    public enum Status {
        UNPUBLISHED,
        PUBLISHED,
        ARCHIVED,
        REJECTED;

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static Status fromJson(String value) {
            return Status.valueOf(value);
        }

        public ProductStatus toProductStatus() {
            return ProductStatus.valueOf(name());
        }
    }
}

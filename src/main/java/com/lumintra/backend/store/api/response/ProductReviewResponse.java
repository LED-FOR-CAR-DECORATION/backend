package com.lumintra.backend.store.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A customer's review of a product")
public record ProductReviewResponse(
        Long reviewId,
        @Schema(description = "Shortened customer name; never the full name, email or id", example = "N. V. An")
        String reviewerName,
        @Schema(example = "5") int rating,
        @Schema(nullable = true) String comment,
        Instant createdAt,
        Instant updatedAt
) {}

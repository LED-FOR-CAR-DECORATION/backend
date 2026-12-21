package com.lumintra.backend.store.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "The current customer's review of a product and whether they may write one")
public record MyProductReviewResponse(
        @Schema(description = "True when the customer bought the product or already has a review to edit") boolean canReview,
        @Schema(description = "Null when the customer has not reviewed the product", nullable = true) ProductReviewResponse review
) {}

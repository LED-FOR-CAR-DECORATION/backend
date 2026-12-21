package com.lumintra.backend.store.api.request;

import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Rating and optional comment for a purchased product")
public record SaveProductReviewRequest(
        @Schema(description = "Stars, 1 to 5", example = "5")
        @NotNull(message = "rating is required")
        @Min(value = ProductReviewEntity.MIN_RATING, message = "rating must be at least 1")
        @Max(value = ProductReviewEntity.MAX_RATING, message = "rating must not exceed 5")
        Integer rating,

        @Schema(description = "Comment; blank is stored as no comment", example = "Bright and easy to install", nullable = true)
        @Size(max = ProductReviewEntity.MAX_COMMENT_LENGTH, message = "comment must not exceed 1000 characters")
        String comment
) {}

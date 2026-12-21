package com.lumintra.backend.store.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

@Schema(description = "Rating summary of a product and one page of its reviews, newest first")
public record ProductReviewsResponse(
        @Schema(description = "Mean of all ratings with one decimal; null without reviews", example = "4.6", nullable = true)
        Double averageRating,
        @Schema(description = "Number of reviews", example = "12") long reviewCount,
        @Schema(description = "Reviews per star, always with keys 1 to 5", example = "{\"5\":9,\"4\":2,\"3\":1,\"2\":0,\"1\":0}")
        Map<Integer, Long> ratingCounts,
        List<ProductReviewResponse> reviews
) {}

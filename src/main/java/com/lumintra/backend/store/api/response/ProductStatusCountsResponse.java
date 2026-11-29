package com.lumintra.backend.store.api.response;

import com.lumintra.backend.store.domain.model.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** PERF-15: management listing tab counts. */
@Schema(description = "Number of store products per status (every status, 0 when empty)")
public record ProductStatusCountsResponse(
        @Schema(description = "Sum of all counts", example = "18")
        long total,

        @Schema(description = "One entry per product status, in declaration order")
        List<StatusCount> counts
) {
    public record StatusCount(
            @Schema(example = "PUBLISHED") ProductStatus status,
            @Schema(example = "12") long count
    ) {}
}

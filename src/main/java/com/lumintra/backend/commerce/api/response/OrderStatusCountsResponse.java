package com.lumintra.backend.commerce.api.response;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** PERF-02: staff order tab counts. */
@Schema(description = "Number of staff fulfillment orders per status (every status, 0 when empty)")
public record OrderStatusCountsResponse(
        @Schema(description = "Sum of all counts", example = "42")
        long total,

        @Schema(description = "One entry per order status, in declaration order")
        List<StatusCount> counts
) {
    public record StatusCount(
            @Schema(example = "PROCESSING") OrderStatus status,
            @Schema(example = "7") long count
    ) {}
}

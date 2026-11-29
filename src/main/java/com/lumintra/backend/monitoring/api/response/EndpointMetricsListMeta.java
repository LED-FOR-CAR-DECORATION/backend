package com.lumintra.backend.monitoring.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

/** Paging fields (same names as {@code PaginationMeta}) plus the time range the rows cover. */
@Schema(description = "Paging information and the time range the listed figures cover")
public record EndpointMetricsListMeta(
        @Schema(example = "0") int page,
        @Schema(example = "20") int size,
        @Schema(example = "74") long totalElements,
        @Schema(example = "4") int totalPages,
        @Schema(example = "true") boolean hasNext,
        @Schema(example = "false") boolean hasPrevious,
        @Schema(description = "Start of the range the figures cover", example = "2026-11-29T09:45:00+07:00") OffsetDateTime from,
        @Schema(description = "End of the range (exclusive)", example = "2026-11-29T10:00:00+07:00") OffsetDateTime to
) {
}

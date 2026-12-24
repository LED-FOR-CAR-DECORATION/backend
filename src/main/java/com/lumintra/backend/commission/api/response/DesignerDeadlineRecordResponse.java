package com.lumintra.backend.commission.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "How reliably the designer meets drawing deadlines")
public record DesignerDeadlineRecordResponse(
        @Schema(description = "Commissions with a drawing handed in or a missed deadline", example = "8")
        long ratedCommissions,
        @Schema(description = "Rated commissions without a missed deadline", example = "7")
        long onTimeCommissions,
        @Schema(description = "onTimeCommissions / ratedCommissions in whole percent, rounded down; null without rated commissions",
                example = "87", nullable = true)
        Integer onTimeRate,
        @Schema(description = "Missed drawing deadlines", example = "1")
        long lateFlags
) {}

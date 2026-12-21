package com.lumintra.backend.commission.api.response;

import com.lumintra.backend.commission.domain.model.CommissionStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A commission whose deadline needs the caller's attention")
public record CommissionDeadlineAlertResponse(
        @Schema(example = "101") Long commissionId,
        @Schema(example = "Logo garage") String title,
        @Schema(description = "INTERNAL_REVIEW means the draft review is late, otherwise the drawing", example = "IN_PROGRESS")
        CommissionStatus status,
        @Schema(example = "2026-12-23T10:00:00Z") Instant slaDueAt,
        @Schema(description = "false while the deadline is still ahead") boolean overdue,
        @Schema(description = "Assigned designer", nullable = true) String designerName
) {}

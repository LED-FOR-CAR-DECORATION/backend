package com.lumintra.backend.commission.api.response;

import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "A designer staff can assign, best match first")
public record DesignerOptionResponse(
        Long designerId,
        String fullName,
        @Schema(description = "Criteria this designer put skill points into")
        List<DesignerCriterionSnapshot> criteria,
        @Schema(description = "How many of the requested criteria the designer has", example = "2")
        int matchedCriteria,
        @Schema(description = "Skill points the designer has in the requested criteria", example = "7")
        int matchedPoints,
        @Schema(description = "Skill points the designer can spend in total", example = "13")
        long totalPoints,
        @Schema(description = "Unfinished commissions the designer currently has", example = "3")
        long activeCommissions
) {}

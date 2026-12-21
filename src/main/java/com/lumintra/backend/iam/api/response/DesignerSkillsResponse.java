package com.lumintra.backend.iam.api.response;

import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "A designer's skill points and where they are spent")
public record DesignerSkillsResponse(
        @Schema(description = "Starting points plus one per completed commission", example = "13")
        long totalPoints,
        @Schema(description = "Points not spent yet", example = "4")
        long remainingPoints,
        @Schema(description = "Commissions this designer completed", example = "3")
        long completedCommissions,
        List<DesignerCriterionSnapshot> criteria
) {}

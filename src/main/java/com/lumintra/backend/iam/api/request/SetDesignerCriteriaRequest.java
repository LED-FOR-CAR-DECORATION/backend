package com.lumintra.backend.iam.api.request;

import com.lumintra.backend.iam.domain.model.SkillPointRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "How a designer's skill points are spent; replaces the previous allocation")
public record SetDesignerCriteriaRequest(
        @NotNull(message = "criteria is required")
        @Size(max = 100, message = "criteria must not contain more than 100 items")
        @Schema(description = "Criteria with at least one point; empty takes every point back")
        List<@NotNull @Valid Allocation> criteria
) {

    public record Allocation(
            @NotNull(message = "criterionId is required")
            @Positive(message = "criterionId must be positive")
            @Schema(description = "Active criterion id", example = "1")
            Long criterionId,
            @NotNull(message = "points is required")
            @Min(value = 1, message = "points must be at least 1")
            @Max(value = SkillPointRules.MAX_POINTS_PER_CRITERION, message = "points must not exceed 10")
            @Schema(example = "3")
            Integer points
    ) {}
}

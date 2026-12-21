package com.lumintra.backend.iam.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "A designer's whole allocation of skill points; saved points can only stay or grow")
public record SetDesignerCriteriaRequest(
        @NotNull(message = "criteria is required")
        @Size(max = 100, message = "criteria must not contain more than 100 items")
        @Schema(description = "Every criterion with at least one point, including the ones already saved")
        List<@NotNull @Valid Allocation> criteria
) {

    public record Allocation(
            @NotNull(message = "criterionId is required")
            @Positive(message = "criterionId must be positive")
            @Schema(description = "Active criterion id", example = "1")
            Long criterionId,
            @NotNull(message = "points is required")
            @Min(value = 1, message = "points must be at least 1")
            @Schema(example = "3")
            Integer points
    ) {}
}

package com.lumintra.backend.iam.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "The full set of criteria a designer has; replaces the previous set")
public record SetDesignerCriteriaRequest(
        @NotNull(message = "criterionIds is required")
        @Size(max = 100, message = "criterionIds must not contain more than 100 ids")
        @Schema(description = "Active criterion ids; empty clears them", example = "[1, 4]")
        List<@NotNull @Positive(message = "criterionIds must be positive") Long> criterionIds
) {}

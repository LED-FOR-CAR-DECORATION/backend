package com.lumintra.backend.commission.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Request payload to assign a paid commission ticket to an internal designer")
public record AssignCommissionRequest(
        @NotNull(message = "Designer ID is required")
        @Positive(message = "Designer ID must be greater than 0")
        @Schema(description = "Target designer employee ID", example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
        Long designerId,

        @Size(max = 20, message = "criterionIds must not contain more than 20 ids")
        @Schema(description = "Criteria staff matched the designer with, kept on the commission", example = "[1, 4]")
        List<@NotNull @Positive(message = "criterionIds must be positive") Long> criterionIds
) {
    public AssignCommissionRequest(Long designerId) {
        this(designerId, null);
    }
}

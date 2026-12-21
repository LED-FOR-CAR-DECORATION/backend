package com.lumintra.backend.iam.api.request;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignCriterionEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Name of a shared design criterion")
public record SaveDesignCriterionRequest(
        @NotBlank(message = "name must not be blank")
        @Size(max = DesignCriterionEntity.MAX_NAME_LENGTH, message = "name must not exceed 50 characters")
        @Schema(description = "Shown to designers and staff", example = "Chibi")
        String name
) {}

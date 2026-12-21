package com.lumintra.backend.iam.api.request;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerSkillEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "A skill the designer adds to their own profile")
public record AddDesignerSkillRequest(
        @Schema(description = "Skill name", example = "Pixel art động", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "name is required")
        @Size(max = DesignerSkillEntity.MAX_NAME_LENGTH, message = "name must be at most 50 characters")
        String name
) {
}

package com.lumintra.backend.iam.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A skill declared by a designer")
public record DesignerSkillResponse(
        @Schema(example = "7", requiredMode = Schema.RequiredMode.REQUIRED) Long skillId,
        @Schema(example = "Pixel art động", requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(example = "2026-12-21T08:00:00Z") Instant createdAt
) {
}

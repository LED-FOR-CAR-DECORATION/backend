package com.lumintra.backend.character.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** PERF-12: one character with every version, so the studio does not page through the whole character list. */
@Schema(description = "Character summary (same shape as the designer list item) plus all its versions, newest first")
public record CharacterDetailResponse(
        @Schema(description = "Character summary, identical to an item of GET /api/management/designer/characters")
        DesignerCharacterItem character,

        @Schema(description = "All versions, newest first (same items as GET /api/management/characters/{id}/versions)")
        List<CharacterVersionResponse> versions
) {}

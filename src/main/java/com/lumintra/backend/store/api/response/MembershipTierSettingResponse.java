package com.lumintra.backend.store.api.response;

import com.lumintra.backend.store.domain.model.MemberTier;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Display name and frame of one membership tier")
public record MembershipTierSettingResponse(
        @Schema(description = "Tier", example = "GOLD") MemberTier tier,
        @Schema(description = "Name shown on the tier badge", example = "VÀNG") String displayName,
        @Schema(description = "Built-in frame style used for this tier", example = "GOLD") MemberTier frameStyle) {}

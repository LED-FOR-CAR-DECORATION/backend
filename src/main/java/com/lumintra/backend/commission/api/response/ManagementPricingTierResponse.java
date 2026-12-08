package com.lumintra.backend.commission.api.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Management pricing preset/tier detail including configuration, active status, trigger options, and bundled options")
@Builder
public record ManagementPricingTierResponse(
        @Schema(description = "Unique tier ID", example = "1")
        Long tierId,

        @Schema(description = "Unique tier code identifier", example = "BASIC")
        String tierCode,

        @Schema(description = "Display name of the tier", example = "Gói Cơ Bản (Basic Package)")
        String tierName,

        @Schema(description = "Marketing and deliverable description", example = "Gói thiết kế tĩnh tiêu chuẩn.")
        String description,

        @Schema(description = "Base tier price in VND", example = "79000.00")
        BigDecimal basePrice,

        @Schema(description = "Informational CUSTOM mode calculated price for identical options in VND", example = "100000.00")
        BigDecimal customCalculatedPrice,

        @Schema(description = "Informational savings amount in VND compared to CUSTOM mode", example = "21000.00")
        BigDecimal savingsAmount,

        @Schema(description = "Discount percentage applied to bundled options", example = "21.00")
        BigDecimal discountPercent,

        @Schema(description = "Included revision quota", example = "1")
        int maxRevisions,

        @Schema(description = "Extra revision fee percentage surcharge (default 10%)", example = "10.00")
        BigDecimal extraRevisionFeePercent,

        @Schema(description = "Flag indicating if this is the dynamic CUSTOM configurator", example = "false")
        boolean isCustom,

        @Schema(description = "Whether the tier is active and visible to customers", example = "true")
        boolean isActive,

        @Schema(description = "Display order sequence", example = "1")
        int displayOrder,

        @Schema(description = "Optional option IDs that filter/display this preset (empty applies globally)")
        List<Long> triggerOptionIds,

        @Schema(description = "List of bundled rule options included in this tier")
        List<BundledOptionResponse> includedOptions,

        @Schema(description = "List of option IDs bundled in this tier for fast management lookup")
        List<Long> includedOptionIds,

        @Schema(description = "Per-tier rule configurations controlling enabled rules, bundled options, and fixed/customer inputs")
        List<TierRuleConfigResponse> ruleConfigs
) {}

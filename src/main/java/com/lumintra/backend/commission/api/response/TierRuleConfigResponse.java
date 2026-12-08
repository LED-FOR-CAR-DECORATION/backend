package com.lumintra.backend.commission.api.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.util.List;

@Schema(description = "Per-tier configuration for a pricing rule")
@Builder
public record TierRuleConfigResponse(
        @Schema(description = "Pricing rule config ID", example = "2")
        Long configId,

        @Schema(description = "Whether this rule is enabled for the tier", example = "true")
        boolean enabled,

        @Schema(description = "Option IDs bundled/locked in this tier for this rule")
        List<Long> includedOptionIds,

        @Schema(description = "Whether the customer can enter/pick extra input at Step 2", example = "false")
        boolean allowCustomerInput,

        @Schema(description = "Fixed quantity included in this tier when rule is QUANTITY and allowCustomerInput is false", nullable = true)
        Integer fixedQuantity,

        @Schema(description = "Fixed text value included in this tier when rule is TEXT_INPUT and allowCustomerInput is false", nullable = true)
        String fixedTextValue
) {}

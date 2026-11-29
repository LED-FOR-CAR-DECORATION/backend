package com.lumintra.backend.store.api.response;

import com.lumintra.backend.store.domain.model.ProductType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/** PERF-09: counts the storefront filter panel needs, without loading the whole catalog. */
@Schema(description = "Facets of the published catalog: count per type, per tag and the price range")
public record ProductFacetsResponse(
        @Schema(description = "Published products matching productType (all types when omitted)", example = "42")
        long total,

        @Schema(description = "Published products per type (always over every type, so the type tabs can show their counts)")
        List<TypeCount> types,

        @Schema(description = "Published products per tag within productType, most used first")
        List<TagCount> tags,

        @Schema(description = "Lowest base price within productType (null when empty)", example = "50000.00", nullable = true)
        BigDecimal minPrice,

        @Schema(description = "Highest base price within productType (null when empty)", example = "1500000.00", nullable = true)
        BigDecimal maxPrice
) {
    public record TypeCount(@Schema(example = "LED") ProductType productType, @Schema(example = "12") long count) {}

    public record TagCount(@Schema(example = "Cyberpunk") String name, @Schema(example = "7") long count) {}
}

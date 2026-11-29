package com.lumintra.backend.store.api.request;

import com.lumintra.backend.store.api.request.validation.ValidPriceRange;
import com.lumintra.backend.store.domain.model.ProductType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@ValidPriceRange
@Schema(description = "Filter parameters for browsing products in store catalog")
public record ProductFilterRequest(
        @Schema(description = "Filter by product type", example = "LED")
        ProductType productType,

        @Schema(description = "Filter by tag/category name", example = "Cyberpunk")
        String categoryTag,

        @Schema(description = "PERF-09: keep products carrying ANY of these tags (repeat the parameter or comma-separate, case-insensitive)", example = "Cyberpunk,Anime")
        @Size(max = 20, message = "tags must not contain more than 20 values")
        List<String> tags,

        @Schema(description = "PERF-09: case-insensitive search in product name, description and tag names", example = "samurai")
        @Size(max = 100, message = "q must not exceed 100 characters")
        String q,

        @Schema(description = "Minimum price", example = "100000")
        @Min(value = 0, message = "minPrice must be greater than or equal to 0")
        BigDecimal minPrice,

        @Schema(description = "Maximum price", example = "500000")
        @Min(value = 0, message = "maxPrice must be greater than or equal to 0")
        BigDecimal maxPrice,

        @Schema(description = "PERF-09: sort order (ties broken by product id). Omitted keeps the previous unsorted order", example = "priceAsc", allowableValues = {"newest", "priceAsc", "priceDesc", "name", "nameDesc"})
        @Pattern(regexp = "^(newest|priceAsc|priceDesc|name|nameDesc)$", message = "sort must be one of newest, priceAsc, priceDesc, name, nameDesc")
        String sort,

        @Schema(description = "Page number (0-indexed)", example = "0", defaultValue = "0")
        @Min(value = 0, message = "page must be greater than or equal to 0")
        Integer page,

        @Schema(description = "Page size (1-100)", example = "20", defaultValue = "20")
        @Min(value = 1, message = "size must be at least 1")
        @Max(value = 100, message = "size must not exceed 100")
        Integer size
) {
    public ProductFilterRequest {
        page = (page != null) ? page : 0;
        size = (size != null) ? size : 20;
        tags = normalizeTags(tags);
        q = (q != null && !q.isBlank()) ? q.trim() : null;
        sort = (sort != null && !sort.isBlank()) ? sort.trim() : null;
    }

    public ProductFilterRequest() {
        this(null, null, null, null, 0, 20);
    }

    public ProductFilterRequest(ProductType productType, String categoryTag, BigDecimal minPrice, BigDecimal maxPrice,
                                Integer page, Integer size) {
        this(productType, categoryTag, null, null, minPrice, maxPrice, null, page, size);
    }

    public ProductFilterRequest(ProductType productType, String categoryTag) {
        this(productType, categoryTag, null, null, 0, 20);
    }

    public ProductFilterRequest(BigDecimal minPrice, BigDecimal maxPrice) {
        this(null, null, minPrice, maxPrice, 0, 20);
    }

    public ProductFilterRequest(Integer page, Integer size) {
        this(null, null, null, null, page, size);
    }

    /**
     * Generates a deterministic, namespaced cache key segment for catalog browsing queries.
     * Example: "p=0:s=20:t=LED:tag=ambient:min=100000:max=500000"
     */
    public String toCacheKey() {
        String tag = (categoryTag != null && !categoryTag.isBlank()) ? categoryTag.trim().toLowerCase() : "ALL";
        String type = (productType != null) ? productType.name() : "ALL";
        String min = (minPrice != null) ? (minPrice.compareTo(BigDecimal.ZERO) == 0 ? "0" : minPrice.stripTrailingZeros().toPlainString()) : "0";
        String max = (maxPrice != null) ? (maxPrice.compareTo(BigDecimal.ZERO) == 0 ? "0" : maxPrice.stripTrailingZeros().toPlainString()) : "INF";
        String key = String.format("p=%d:s=%d:t=%s:tag=%s:min=%s:max=%s", page, size, type, tag, min, max);
        // PERF-09: new parameters are appended only when present so existing keys stay unchanged.
        if (tags != null) {
            key += ":tags=" + String.join(",", tags);
        }
        if (sort != null) {
            key += ":sort=" + sort;
        }
        // Plan lists now carry subscriptionDetails: a new key so entries cached without them are not served.
        if (productType == ProductType.SUBSCRIPTION) {
            key += ":v=2";
        }
        return key;
    }

    /** Free-text searches are not cached: their keys are unbounded and each one is rarely repeated. */
    public boolean cacheable() {
        return q == null;
    }

    /** Lower-cased, trimmed, de-duplicated and sorted so equivalent requests share a cache key; empty becomes null. */
    private static List<String> normalizeTags(List<String> raw) {
        if (raw == null) {
            return null;
        }
        List<String> normalized = raw.stream()
                .filter(Objects::nonNull)
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(value -> !value.isEmpty())
                .distinct()
                .sorted()
                .toList();
        return normalized.isEmpty() ? null : normalized;
    }
}

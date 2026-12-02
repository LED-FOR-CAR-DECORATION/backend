package com.lumintra.backend.store.api.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lumintra.backend.store.domain.model.ProductType;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Builder
public record RecommendedProductResponse(
        Long productId,
        String productName,
        String description,
        ProductType productType,
        BigDecimal basePrice,
        String thumbnailUrl,
        List<String> galleryUrls,
        List<ProductListResponse.ProductItem.TagItem> tags,
        Instant createdAt,
        long soldCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Long stockQuantity,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer rank,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String reason,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Instant latestStockedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        ProductDetailResponse.LedDetail ledDetails,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        ProductDetailResponse.SubscriptionDetail subscriptionDetails
) {
}

package com.lumintra.backend.store.api.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.store.domain.model.ProductType;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Builder
public record ProductListResponse(
        List<ProductItem> items,
        PaginationMeta meta
) {
    @Builder
    public record ProductItem(
            Long productId,
            String productName,
            String description,
            ProductType productType,
            BigDecimal basePrice,
            String thumbnailUrl,
            List<String> galleryUrls,
            List<TagItem> tags,
            Instant createdAt,
            /** Total valid units sold across non-canceled/non-unpaid orders. */
            long soldCount,
            /** Plan benefits, only on SUBSCRIPTION items, so the plan list needs no detail call per plan. */
            @JsonInclude(JsonInclude.Include.NON_NULL)
            ProductDetailResponse.SubscriptionDetail subscriptionDetails
    ) {
        @Builder
        public record TagItem(
                Long tagId,
                String name,
                String description
        ) {}
    }
}

package com.lumintra.backend.commerce.api.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.lumintra.backend.store.domain.model.ProductType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

@Schema(description = "Active shopping cart response for the authenticated customer")
public record CartResponse(
        @Schema(description = "Unique identifier of the shopping cart", example = "101", requiredMode = Schema.RequiredMode.REQUIRED)
        Long cartId,

        @Schema(description = "List of items currently in the shopping cart", requiredMode = Schema.RequiredMode.REQUIRED)
        List<CartItemResponse> items,

        @Schema(description = "ISO-8601 UTC timestamp when the cart was last updated", example = "2026-11-10T03:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant updatedAt,

        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        @Schema(description = "Automatic stock adjustments applied when viewing the cart (quantity reduced or out of stock)", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        List<CartStockAdjustment> stockAdjustments
) {
    public CartResponse(Long cartId, List<CartItemResponse> items, Instant updatedAt) {
        this(cartId, items, updatedAt, Collections.emptyList());
    }

    @Schema(description = "Line item in the shopping cart with real-time pricing and availability status")
    @Builder
    public record CartItemResponse(
            @Schema(description = "Unique identifier of the cart item", example = "501", requiredMode = Schema.RequiredMode.REQUIRED)
            Long cartItemId,

            @Schema(description = "Product identifier", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
            Long productId,

            @Schema(description = "Current product name", example = "LED Matrix Panel 32x32", requiredMode = Schema.RequiredMode.REQUIRED)
            String productName,

            @Schema(description = "Product type classification", example = "LED", requiredMode = Schema.RequiredMode.REQUIRED)
            ProductType productType,

            @Schema(description = "Product thumbnail image URL", example = "https://img.lumintra.shop/matrix32.png", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            String thumbnailUrl,

            @Schema(description = "Requested quantity in cart (0 when auto-adjusted by system due to out-of-stock)", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
            int quantity,

            @Schema(description = "Current unit price sourced from product base_price", example = "350000.00", requiredMode = Schema.RequiredMode.REQUIRED)
            BigDecimal unitPrice,

            @Schema(description = "Line item subtotal calculated as unitPrice * quantity", example = "700000.00", requiredMode = Schema.RequiredMode.REQUIRED)
            BigDecimal subtotal,

            @JsonProperty("isAvailable")
            @Schema(description = "Indicates whether this item can currently be purchased", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
            boolean isAvailable,

            @Schema(description = "Machine-readable unavailability reason when isAvailable is false; null when available", example = "OUT_OF_STOCK", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            String unavailableReason,

            @Schema(description = "ISO-8601 UTC timestamp when the item was added to cart", example = "2026-11-10T02:15:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
            Instant addedAt,

            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Schema(description = "Highest quantity allowed for this line: 1 for digital products and bundles that include a character; null when only stock limits it", example = "1", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            Integer maxQuantity,

            @Schema(description = "Whether this line ships physical hardware (an LED product or a bundle containing LED)", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
            boolean requiresShipping,

            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Schema(description = "Current available hardware stock for LED products and bundles containing LED; null for digital products", example = "4", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            Long availableStock
    ) {}

    @Schema(description = "Record of a cart item automatically adjusted by the system to match current stock")
    @Builder
    public record CartStockAdjustment(
            @Schema(description = "Cart item identifier", example = "501", requiredMode = Schema.RequiredMode.REQUIRED)
            Long cartItemId,

            @Schema(description = "Product identifier", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
            Long productId,

            @Schema(description = "Product name", example = "LED Matrix Panel 32x32", requiredMode = Schema.RequiredMode.REQUIRED)
            String productName,

            @Schema(description = "Quantity in cart before stock reconciliation", example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
            int previousQuantity,

            @Schema(description = "Quantity in cart after stock reconciliation (0 when out of stock)", example = "4", requiredMode = Schema.RequiredMode.REQUIRED)
            int newQuantity,

            @Schema(description = "Current available stock count", example = "4", requiredMode = Schema.RequiredMode.REQUIRED)
            long availableStock,

            @Schema(description = "Adjustment reason: REDUCED or OUT_OF_STOCK", example = "REDUCED", requiredMode = Schema.RequiredMode.REQUIRED)
            String reason
    ) {
        public static final String REASON_REDUCED = "REDUCED";
        public static final String REASON_OUT_OF_STOCK = "OUT_OF_STOCK";
    }
}

package com.lumintra.backend.commerce.api.response;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** PERF-05: everything the staff device-linking screen needs for one order, in one response. */
@Schema(description = "LED hardware requirements, linked devices and in-stock candidates for each physical line of an order")
public record OrderFulfillmentOptionsResponse(
        @Schema(description = "Order identifier", example = "102")
        Long orderId,

        @Schema(description = "Current order status", example = "PROCESSING")
        OrderStatus status,

        @Schema(description = "Whether devices can be linked now (status PROCESSING or PARTIALLY_FULFILLED)", example = "true")
        boolean linkable,

        @Schema(description = "LED units required by the whole order (same figure as the link endpoint progress)", example = "3")
        long orderRequiredCount,

        @Schema(description = "LED units already linked to the order", example = "1")
        long orderLinkedCount,

        @Schema(description = "One entry per line that carries LED hardware (LED products and bundles with LED items)")
        List<ItemOptions> items
) {
    @Schema(description = "Fulfillment state of one order line")
    public record ItemOptions(
            @Schema(example = "501") Long orderItemId,
            @Schema(example = "12") Long productId,
            @Schema(example = "Lumintra LED Matrix v1") String productName,
            @Schema(example = "LED") String productType,
            @Schema(description = "Units the link endpoint accepts for this line", example = "2") long requiredCount,
            @Schema(description = "Units already linked to this line", example = "1") long linkedCount,
            @Schema(description = "LED models a device for this line may have") List<Long> modelIds,
            @Schema(description = "Devices linked to this line") List<Device> linkedDevices,
            @Schema(description = "IN_STOCK devices of the line models (capped per model)") List<Device> inStockCandidates,
            @Schema(description = "Total IN_STOCK devices of the line models (not capped)", example = "37") long inStockCount
    ) {}

    @Schema(description = "Physical LED unit")
    public record Device(
            @Schema(example = "900") Long instanceId,
            @Schema(example = "3") Long modelId,
            @Schema(example = "LED Matrix 32x64") String modelName,
            @Schema(example = "SN-0001") String serialNumber,
            @Schema(example = "AA:BB:CC:DD:EE:FF") String macAddress,
            @Schema(example = "IN_STOCK") String status,
            @Schema(description = "Order line the unit is linked to (null for candidates)", example = "501", nullable = true) Long orderItemId
    ) {}
}

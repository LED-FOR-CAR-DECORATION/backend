package com.lumintra.backend.commerce.api.response;

import com.lumintra.backend.commerce.domain.model.DeliveryStatus;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Result of staff return inspection for a DELIVERY_FAILED order")
public record InspectReturnedOrderResponse(
        @Schema(description = "Order identifier", example = "104", requiredMode = Schema.RequiredMode.REQUIRED)
        Long orderId,

        @Schema(description = "Current order status", example = "DELIVERY_FAILED", requiredMode = Schema.RequiredMode.REQUIRED)
        OrderStatus orderStatus,

        @Schema(description = "Updated delivery status", example = "RETURNED", requiredMode = Schema.RequiredMode.REQUIRED)
        DeliveryStatus deliveryStatus,

        @Schema(description = "LED instance IDs marked DECOMMISSIONED and automatically unlinked from the order", requiredMode = Schema.RequiredMode.REQUIRED)
        List<Long> decommissionedInstanceIds,

        @Schema(description = "Intact LED instance IDs kept linked to the order in RETURNED status", requiredMode = Schema.RequiredMode.REQUIRED)
        List<Long> intactInstanceIds,

        @Schema(description = "Number of intact LED instances still linked to the order", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
        long remainingLinkedCount,

        @Schema(description = "Total LED hardware units required by the order", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        long requiredLedCount,

        @Schema(description = "ISO-8601 UTC timestamp when return inspection was confirmed", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant returnInspectedAt,

        @Schema(description = "Staff return inspection note", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        String returnInspectionNote
) {}

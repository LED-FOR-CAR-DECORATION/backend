package com.lumintra.backend.commerce.api.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "Payload to link a physical LED unit to an order item via either serialNumber (web) or signed factory qrPayload (mobile scan)")
public record LinkOrderFulfillmentDeviceRequest(
        @Schema(
                description = "ID of the order item to be fulfilled (retrieved from GET /api/management/staff/orders/{id})",
                example = "2",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotNull(message = "orderItemId must not be null")
        @Positive(message = "orderItemId must be positive")
        Long orderItemId,

        @Schema(
                description = "Serial number printed on the LED unit label or packaging (provide either serialNumber OR qrPayload)",
                example = "LMT-64X64-SEED-0001",
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED
        )
        String serialNumber,

        @Schema(
                description = "Signed compact factory QR JSON payload scanned from the physical LED sticker (provide either qrPayload OR serialNumber)",
                example = "{\"v\":1,\"sn\":\"LMT-64X64-SEED-0001\",\"mac\":\"AA:BB:CC:11:22:01\",\"sig\":\"...\"}",
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED
        )
        String qrPayload
) {
    public LinkOrderFulfillmentDeviceRequest {
        serialNumber = normalizeBlankToNull(serialNumber);
        qrPayload = normalizeBlankToNull(qrPayload);
    }

    public LinkOrderFulfillmentDeviceRequest(Long orderItemId, String serialNumber) {
        this(orderItemId, serialNumber, null);
    }

    @JsonIgnore
    public boolean hasSerialNumber() {
        return serialNumber != null && !serialNumber.isBlank();
    }

    @JsonIgnore
    public boolean hasQrPayload() {
        return qrPayload != null && !qrPayload.isBlank();
    }

    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "Exactly one of serialNumber or qrPayload must be provided")
    public boolean isExactlyOneDeviceIdentifierProvided() {
        return hasSerialNumber() ^ hasQrPayload();
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}

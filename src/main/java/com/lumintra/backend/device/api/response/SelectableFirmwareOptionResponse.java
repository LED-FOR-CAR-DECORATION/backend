package com.lumintra.backend.device.api.response;

import com.lumintra.backend.device.domain.model.FirmwareStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.Instant;

@Builder
@Schema(description = "Selectable firmware release option that can be assigned when creating a new LED model")
public record SelectableFirmwareOptionResponse(
        @Schema(description = "Source firmware release identifier", example = "12")
        Long firmwareId,

        @Schema(description = "Semantic firmware version", example = "1.2.0")
        String version,

        @Schema(description = "Current lifecycle status of the source firmware release", example = "ACTIVE")
        FirmwareStatus status,

        @Schema(description = "ID of the LED model this firmware release was originally uploaded for", example = "1")
        Long sourceModelId,

        @Schema(description = "Display name of the source LED model", example = "Tấm LED Lumintra 64×64 Cao Cấp")
        String sourceModelName,

        @Schema(description = "Matrix width in pixels of the source LED model", example = "64")
        Integer widthPx,

        @Schema(description = "Matrix height in pixels of the source LED model", example = "64")
        Integer heightPx,

        @Schema(description = "Release notes / changelog of the firmware", example = "Cải thiện ổn định kết nối BLE và giảm độ trễ hiển thị.")
        String changelog,

        @Schema(description = "Binary file size in bytes", example = "524288")
        Long fileSizeBytes,

        @Schema(description = "Timestamp when the firmware was uploaded", example = "2026-11-20T10:00:00Z")
        Instant uploadedAt
) {
}


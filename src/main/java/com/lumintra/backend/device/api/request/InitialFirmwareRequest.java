package com.lumintra.backend.device.api.request;

import com.lumintra.backend.device.domain.model.FirmwareVersionNumber;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

@Schema(description = "First firmware release, required when creating an LED model (DEV-02)")
public record InitialFirmwareRequest(
        @Schema(description = "ESP32 firmware image (.bin); must start with the 0xE9 magic byte",
                type = "string", format = "binary", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "file is required")
        MultipartFile file,

        @Schema(description = "Semantic version MAJOR.MINOR.PATCH", example = "1.0.0",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "version is required")
        @Size(max = 32, message = "version cannot exceed 32 characters")
        @Pattern(regexp = FirmwareVersionNumber.PATTERN, message = "version must follow MAJOR.MINOR.PATCH, e.g. 1.2.0")
        String version,

        @Schema(description = "Release notes shown to admins and customers", example = "Initial release",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "changelog is required")
        @Size(max = 5000, message = "changelog cannot exceed 5000 characters")
        String changelog
) {
}

package com.lumintra.backend.iam.api.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.URL;

@Schema(description = "Replace the profile cover image. Null or blank removes the cover.")
public record UpdateCurrentProfileCoverRequest(
        @Schema(
                        description =
                                "Absolute HTTP(S) cover image URL, maximum 255 characters, usually the"
                                        + " publicUrl of a PROFILE_COVER upload. Null or blank removes"
                                        + " the cover.",
                        example = "https://storage.googleapis.com/bucket/store/users/42/cover/cover.png",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                @Size(max = 255, message = "Cover URL must not exceed 255 characters")
                @Pattern(regexp = "^https?://\\S+$", message = "Cover must be an HTTP or HTTPS URL")
                @URL(message = "Cover must be a valid URL")
                String cover) {
    public UpdateCurrentProfileCoverRequest {
        cover = cover == null || cover.isBlank() ? null : cover.strip();
    }
}

package com.lumintra.backend.store.api.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.*;

import org.hibernate.validator.constraints.URL;

import java.math.BigDecimal;
import java.util.List;

public record CreateSubscriptionRequest(
        @NotBlank @Size(max = 255) String planName,
        @NotBlank @Size(max = 100) String planCode,
        @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
        String description,
        @Size(max = 500) @URL @Pattern(regexp = "https?://\\S+") String thumbnailUrl,
        List<@NotBlank @Size(max = 500) @Pattern(regexp = "https?://\\S+") @URL String> galleryUrls,
        @JsonProperty("isLifetime") @NotNull Boolean lifetime,
        @Positive Integer durationDays,
        Boolean allAccessCharacters,
        @Min(0) @Max(100) Integer maxCommissionRevisions,
        @Min(1) @Max(100) Integer maxMobileProfiles,
        @Min(1) @Max(100) Integer maxDiyDesigns,
        List<@NotNull @Positive Long> tagIds) {
    public CreateSubscriptionRequest(
            String planName,
            String planCode,
            BigDecimal basePrice,
            String description,
            String thumbnailUrl,
            Boolean lifetime,
            Integer durationDays,
            Boolean allAccessCharacters,
            List<Long> tagIds) {
        this(
                planName,
                planCode,
                basePrice,
                description,
                thumbnailUrl,
                null,
                lifetime,
                durationDays,
                false,
                0,
                3,
                3,
                tagIds);
    }

    public CreateSubscriptionRequest(
            String planName,
            String planCode,
            BigDecimal basePrice,
            String description,
            String thumbnailUrl,
            List<String> galleryUrls,
            Boolean lifetime,
            Integer durationDays,
            Boolean allAccessCharacters,
            List<Long> tagIds) {
        this(
                planName,
                planCode,
                basePrice,
                description,
                thumbnailUrl,
                galleryUrls,
                lifetime,
                durationDays,
                false,
                0,
                3,
                3,
                tagIds);
    }

    public CreateSubscriptionRequest(
            String planName,
            String planCode,
            BigDecimal basePrice,
            String description,
            String thumbnailUrl,
            List<String> galleryUrls,
            Boolean lifetime,
            Integer durationDays,
            Boolean allAccessCharacters,
            Integer maxCommissionRevisions,
            List<Long> tagIds) {
        this(
                planName,
                planCode,
                basePrice,
                description,
                thumbnailUrl,
                galleryUrls,
                lifetime,
                durationDays,
                false,
                maxCommissionRevisions,
                3,
                3,
                tagIds);
    }

    public CreateSubscriptionRequest(
            String planName,
            String planCode,
            BigDecimal basePrice,
            String description,
            String thumbnailUrl,
            List<String> galleryUrls,
            Boolean lifetime,
            Integer durationDays,
            Boolean allAccessCharacters,
            Integer maxCommissionRevisions,
            Integer maxMobileProfiles,
            List<Long> tagIds) {
        this(
                planName,
                planCode,
                basePrice,
                description,
                thumbnailUrl,
                galleryUrls,
                lifetime,
                durationDays,
                false,
                maxCommissionRevisions,
                maxMobileProfiles,
                3,
                tagIds);
    }

    public CreateSubscriptionRequest {
        planName = planName == null ? null : planName.strip();
        planCode = planCode == null ? null : planCode.strip();
        allAccessCharacters = Boolean.FALSE;
        maxCommissionRevisions = maxCommissionRevisions == null ? 0 : maxCommissionRevisions;
        maxMobileProfiles = maxMobileProfiles == null ? 3 : maxMobileProfiles;
        maxDiyDesigns = maxDiyDesigns == null ? 3 : maxDiyDesigns;
    }

    @JsonIgnore
    @AssertTrue(
            message =
                    "durationDays is required for a fixed-term plan and must be omitted for a"
                        + " lifetime plan")
    public boolean isDurationValid() {
        return lifetime == null || lifetime == (durationDays == null);
    }
}

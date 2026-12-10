package com.lumintra.backend.store.api.request;

import com.lumintra.backend.store.domain.model.MemberTier;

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
        List<@NotNull @Positive Long> tagIds,
        @Positive @Max(MAX_DURATION_SECONDS) Long durationSeconds,
        MemberTier memberTier) {

    /** Upper bound for a fixed-term plan: 10 years. */
    public static final long MAX_DURATION_SECONDS = 10L * 365 * 86_400;

    /** Form used before memberTier existed. */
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
            Integer maxDiyDesigns,
            List<Long> tagIds,
            Long durationSeconds) {
        this(planName, planCode, basePrice, description, thumbnailUrl, galleryUrls, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, tagIds,
                durationSeconds, null);
    }

    /** Day-based form used before durationSeconds existed. */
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
            Integer maxDiyDesigns,
            List<Long> tagIds) {
        this(planName, planCode, basePrice, description, thumbnailUrl, galleryUrls, lifetime, durationDays,
                allAccessCharacters, maxCommissionRevisions, maxMobileProfiles, maxDiyDesigns, tagIds, null);
    }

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
                tagIds,
                null);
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
                tagIds,
                null);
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
                tagIds,
                null);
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
                tagIds,
                null);
    }

    public CreateSubscriptionRequest {
        planName = planName == null ? null : planName.strip();
        planCode = planCode == null ? null : planCode.strip();
        allAccessCharacters = Boolean.FALSE;
        maxCommissionRevisions = maxCommissionRevisions == null ? 0 : maxCommissionRevisions;
        maxMobileProfiles = maxMobileProfiles == null ? 3 : maxMobileProfiles;
        maxDiyDesigns = maxDiyDesigns == null ? 3 : maxDiyDesigns;
        // durationSeconds wins; older clients may still send whole days only.
        if (durationSeconds == null && durationDays != null) {
            durationSeconds = durationDays * 86_400L;
        }
    }

    @JsonIgnore
    @AssertTrue(
            message =
                    "Gói có thời hạn phải nhập thời lượng; gói vĩnh viễn không được nhập thời lượng.")
    public boolean isDurationValid() {
        return lifetime == null || lifetime == (durationSeconds == null);
    }
}

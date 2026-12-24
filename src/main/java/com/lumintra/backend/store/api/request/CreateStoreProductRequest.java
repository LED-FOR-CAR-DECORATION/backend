package com.lumintra.backend.store.api.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.model.YoutubeVideoLink;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.hibernate.validator.constraints.URL;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Schema(description = "Create an unpublished LED or CHARACTER product")
public record CreateStoreProductRequest(
        @NotBlank @Size(max = 255) String productName,
        @NotNull @Schema(allowableValues = {"LED", "CHARACTER"}) ProductType productType,
        @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
        String description,
        @Size(max = 500) @Pattern(regexp = "https?://\\S+") @URL String thumbnailUrl,
        List<@NotBlank @Size(max = 500) @Pattern(regexp = "https?://\\S+") @URL String> galleryUrls,
        List<@NotNull @Positive Long> tagIds,
        @Positive Long characterVersionId,
        @Valid LedDetails ledDetails,
        @Positive Long ledModelId,
        @Schema(
                        description =
                                "YouTube review video, LED products only",
                        example = "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                @Size(max = 500)
                @Pattern(
                        regexp = YoutubeVideoLink.OPTIONAL_LINK_REGEX,
                        message = "reviewVideoUrl must be a YouTube video link")
                String reviewVideoUrl) {

    public CreateStoreProductRequest(
            String productName,
            ProductType productType,
            BigDecimal basePrice,
            String description,
            String thumbnailUrl,
            List<String> galleryUrls,
            List<Long> tagIds,
            Long characterVersionId,
            LedDetails ledDetails) {
        this(
                productName,
                productType,
                basePrice,
                description,
                thumbnailUrl,
                galleryUrls,
                tagIds,
                characterVersionId,
                ledDetails,
                null,
                null);
    }

    public CreateStoreProductRequest {
        productName = productName == null ? null : productName.strip();
        reviewVideoUrl = reviewVideoUrl == null ? null : reviewVideoUrl.strip();
    }

    @JsonIgnore
    @AssertTrue(
            message =
                    "CHARACTER requires characterVersionId and excludes ledDetails/ledModelId. LED"
                        + " excludes characterVersionId.")
    public boolean isLinkValid() {
        return productType == null
                || (productType == ProductType.CHARACTER
                        && characterVersionId != null
                        && ledDetails == null
                        && ledModelId == null)
                || (productType == ProductType.LED
                        && characterVersionId == null);
    }

    @JsonIgnore
    @AssertTrue(
            message =
                    "ledDetails is no longer accepted: create the LED model with its firmware first,"
                        + " then link it with ledModelId.")
    public boolean isLedModelCreatedWithFirmware() {
        return productType != ProductType.LED || ledDetails == null;
    }

    @JsonIgnore
    @AssertTrue(message = "reviewVideoUrl is only accepted for LED products.")
    public boolean isReviewVideoAllowed() {
        return productType == null
                || productType == ProductType.LED
                || reviewVideoUrl == null
                || reviewVideoUrl.isEmpty();
    }

    @Schema(description = "No longer accepted; use ledModelId", deprecated = true)
    public record LedDetails(
            @NotBlank @Size(max = 255) String modelName,
            Map<String, Object> spec,
            @NotNull @PositiveOrZero Long stockQuantity) {
        public LedDetails {
            modelName = modelName == null ? null : modelName.strip();
        }
    }
}

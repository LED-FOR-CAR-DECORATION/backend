package com.lumintra.backend.monitoring.api.request;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Locale;

/**
 * Paging, sorting and filtering for endpoint metrics tables (MON-05, and MON-06 later).
 * A JavaBean rather than a record so range-specific requests can extend it.
 * Number filters are inclusive and compared against the rounded values the API returns.
 */
@Getter
@Setter
public class EndpointMetricsListRequest {

    public static final String SORTABLE_COLUMNS = "method|uri|count|requestsPerMinute|avgLatencyMs|p50LatencyMs|p95LatencyMs"
            + "|p99LatencyMs|maxLatencyMs|clientErrors|serverErrors|errorRate";

    @Schema(description = "Zero-based page number", defaultValue = "0", minimum = "0")
    @Min(value = 0, message = "page must be 0 or greater")
    private Integer page = 0;

    @Schema(description = "Rows per page", defaultValue = "20", minimum = "1", maximum = "100")
    @Min(value = 1, message = "size must be between 1 and 100")
    @Max(value = 100, message = "size must be between 1 and 100")
    private Integer size = 20;

    @Schema(description = "Column to sort by", defaultValue = "p95LatencyMs",
            allowableValues = {"method", "uri", "count", "requestsPerMinute", "avgLatencyMs", "p50LatencyMs", "p95LatencyMs",
                    "p99LatencyMs", "maxLatencyMs", "clientErrors", "serverErrors", "errorRate"})
    @Pattern(regexp = "^(" + SORTABLE_COLUMNS + ")$", message = "sortBy must be one of " + SORTABLE_COLUMNS)
    private String sortBy = "p95LatencyMs";

    @Schema(description = "Sort direction. Empty values always go last.", defaultValue = "DESC", allowableValues = {"ASC", "DESC"})
    @Pattern(regexp = "^(?i)(ASC|DESC)$", message = "sortDirection must be ASC or DESC")
    private String sortDirection = "DESC";

    @Schema(description = "Only these HTTP methods (repeat the parameter for several)", example = "GET")
    private List<@Pattern(regexp = "^(GET|HEAD|POST|PUT|PATCH|DELETE)$",
            message = "method must be one of GET, HEAD, POST, PUT, PATCH, DELETE") String> method;

    @Schema(description = "Only routes whose template contains this text (case-insensitive)", example = "orders")
    @Size(max = 255, message = "uri must be at most 255 characters")
    private String uri;

    @PositiveOrZero(message = "minCount must be 0 or greater")
    private Long minCount;
    @PositiveOrZero(message = "maxCount must be 0 or greater")
    private Long maxCount;

    @PositiveOrZero(message = "minRequestsPerMinute must be 0 or greater")
    private Double minRequestsPerMinute;
    @PositiveOrZero(message = "maxRequestsPerMinute must be 0 or greater")
    private Double maxRequestsPerMinute;

    @PositiveOrZero(message = "minAvgLatencyMs must be 0 or greater")
    private Double minAvgLatencyMs;
    @PositiveOrZero(message = "maxAvgLatencyMs must be 0 or greater")
    private Double maxAvgLatencyMs;

    @PositiveOrZero(message = "minP50LatencyMs must be 0 or greater")
    private Double minP50LatencyMs;
    @PositiveOrZero(message = "maxP50LatencyMs must be 0 or greater")
    private Double maxP50LatencyMs;

    @PositiveOrZero(message = "minP95LatencyMs must be 0 or greater")
    private Double minP95LatencyMs;
    @PositiveOrZero(message = "maxP95LatencyMs must be 0 or greater")
    private Double maxP95LatencyMs;

    @PositiveOrZero(message = "minP99LatencyMs must be 0 or greater")
    private Double minP99LatencyMs;
    @PositiveOrZero(message = "maxP99LatencyMs must be 0 or greater")
    private Double maxP99LatencyMs;

    @PositiveOrZero(message = "minMaxLatencyMs must be 0 or greater")
    private Double minMaxLatencyMs;
    @PositiveOrZero(message = "maxMaxLatencyMs must be 0 or greater")
    private Double maxMaxLatencyMs;

    @PositiveOrZero(message = "minClientErrors must be 0 or greater")
    private Long minClientErrors;
    @PositiveOrZero(message = "maxClientErrors must be 0 or greater")
    private Long maxClientErrors;

    @PositiveOrZero(message = "minServerErrors must be 0 or greater")
    private Long minServerErrors;
    @PositiveOrZero(message = "maxServerErrors must be 0 or greater")
    private Long maxServerErrors;

    @Schema(description = "Error rate from 0 to 1")
    @PositiveOrZero(message = "minErrorRate must be between 0 and 1")
    @DecimalMax(value = "1", message = "minErrorRate must be between 0 and 1")
    private Double minErrorRate;
    @Schema(description = "Error rate from 0 to 1")
    @PositiveOrZero(message = "maxErrorRate must be between 0 and 1")
    @DecimalMax(value = "1", message = "maxErrorRate must be between 0 and 1")
    private Double maxErrorRate;

    /** Upper-cased direction; defaults to DESC. */
    public String getSortDirection() {
        return sortDirection == null || sortDirection.isBlank() ? "DESC" : sortDirection.trim().toUpperCase(Locale.ROOT);
    }

    public String getSortBy() {
        return sortBy == null || sortBy.isBlank() ? "p95LatencyMs" : sortBy;
    }

    public Integer getPage() {
        return page == null ? 0 : page;
    }

    public Integer getSize() {
        return size == null ? 20 : size;
    }

    public String getUri() {
        return uri == null || uri.isBlank() ? null : uri.trim();
    }

    @Hidden
    @AssertTrue(message = "minCount must not be greater than maxCount")
    public boolean isCountRangeValid() {
        return ordered(minCount, maxCount);
    }

    @Hidden
    @AssertTrue(message = "minRequestsPerMinute must not be greater than maxRequestsPerMinute")
    public boolean isRequestsPerMinuteRangeValid() {
        return ordered(minRequestsPerMinute, maxRequestsPerMinute);
    }

    @Hidden
    @AssertTrue(message = "minAvgLatencyMs must not be greater than maxAvgLatencyMs")
    public boolean isAvgLatencyRangeValid() {
        return ordered(minAvgLatencyMs, maxAvgLatencyMs);
    }

    @Hidden
    @AssertTrue(message = "minP50LatencyMs must not be greater than maxP50LatencyMs")
    public boolean isP50LatencyRangeValid() {
        return ordered(minP50LatencyMs, maxP50LatencyMs);
    }

    @Hidden
    @AssertTrue(message = "minP95LatencyMs must not be greater than maxP95LatencyMs")
    public boolean isP95LatencyRangeValid() {
        return ordered(minP95LatencyMs, maxP95LatencyMs);
    }

    @Hidden
    @AssertTrue(message = "minP99LatencyMs must not be greater than maxP99LatencyMs")
    public boolean isP99LatencyRangeValid() {
        return ordered(minP99LatencyMs, maxP99LatencyMs);
    }

    @Hidden
    @AssertTrue(message = "minMaxLatencyMs must not be greater than maxMaxLatencyMs")
    public boolean isMaxLatencyRangeValid() {
        return ordered(minMaxLatencyMs, maxMaxLatencyMs);
    }

    @Hidden
    @AssertTrue(message = "minClientErrors must not be greater than maxClientErrors")
    public boolean isClientErrorsRangeValid() {
        return ordered(minClientErrors, maxClientErrors);
    }

    @Hidden
    @AssertTrue(message = "minServerErrors must not be greater than maxServerErrors")
    public boolean isServerErrorsRangeValid() {
        return ordered(minServerErrors, maxServerErrors);
    }

    @Hidden
    @AssertTrue(message = "minErrorRate must not be greater than maxErrorRate")
    public boolean isErrorRateRangeValid() {
        return ordered(minErrorRate, maxErrorRate);
    }

    private static <T extends Comparable<T>> boolean ordered(T min, T max) {
        return min == null || max == null || min.compareTo(max) <= 0;
    }
}

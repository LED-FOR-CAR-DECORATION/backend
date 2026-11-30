package com.lumintra.backend.monitoring.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One row of the endpoint metrics table (MON-05). Latency fields and errorRate are null when the
 * endpoint had no requests, which cannot happen for listed rows but keeps the shape uniform.
 */
@Schema(description = "Traffic, latency and errors of one endpoint (HTTP method + route template) over the selected range")
public record EndpointMetricsItem(
        @Schema(example = "GET") String method,
        @Schema(example = "/api/management/staff/orders/{id}") String uri,
        @Schema(example = "980") long count,
        @Schema(description = "Requests divided by the minutes in the range", example = "65.3") double requestsPerMinute,
        @Schema(example = "1539.8") Double avgLatencyMs,
        @Schema(example = "1500.0") Double p50LatencyMs,
        @Schema(example = "3000.0") Double p95LatencyMs,
        @Schema(example = "5000.0") Double p99LatencyMs,
        @Schema(example = "5523.8") Double maxLatencyMs,
        @Schema(example = "0") long clientErrors,
        @Schema(example = "0") long serverErrors,
        @Schema(description = "Server errors (5xx) divided by requests, from 0 to 1", example = "0.0") Double errorRate
) {
}

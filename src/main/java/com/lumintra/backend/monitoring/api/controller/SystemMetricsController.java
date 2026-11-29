package com.lumintra.backend.monitoring.api.controller;

import com.lumintra.backend.monitoring.api.request.HistoryEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.request.LiveEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.request.LiveSystemMetricsRequest;
import com.lumintra.backend.monitoring.api.request.MetricsHistoryRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.api.response.LiveSystemMetricsResponse;
import com.lumintra.backend.monitoring.api.response.MetricsHistoryResponse;
import com.lumintra.backend.monitoring.application.GetLiveSystemMetricsUseCase;
import com.lumintra.backend.monitoring.application.GetMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListEndpointMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListLiveEndpointMetricsUseCase;
import com.lumintra.backend.shared.exception.ErrorResponse;
import com.lumintra.backend.shared.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(
        name = "System Monitoring",
        description = "Endpoints for ADMIN to monitor API performance and the health of the backend's components (Feature 17)"
)
@RestController
@RequestMapping("/api/management/admin/system/metrics")
@RequiredArgsConstructor
public class SystemMetricsController {

    private final GetLiveSystemMetricsUseCase getLiveSystemMetricsUseCase;
    private final GetMetricsHistoryUseCase getMetricsHistoryUseCase;
    private final ListLiveEndpointMetricsUseCase listLiveEndpointMetricsUseCase;
    private final ListEndpointMetricsHistoryUseCase listEndpointMetricsHistoryUseCase;

    @Operation(
            summary = "Get live system metrics",
            description = """
                    Returns API traffic, latency (avg, p50/p95/p99, max) and error counts over the last 5, 15 or 60 \
                    completed minutes, plus current database, Redis and JVM health. The per-endpoint table is \
                    GET /api/management/admin/system/metrics/endpoints. \
                    Figures come from the in-memory per-minute snapshots of the instance that serves the request and \
                    reset when it restarts. Percentiles are estimated from fixed latency buckets (BR-GEN-26). \
                    Intended to be polled every 10-15 seconds."""
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Live metrics retrieved successfully. Components that are unreachable are reported as DOWN."
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid window",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Validation Failed",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Invalid request parameter",
                                              "status": 400,
                                              "timestamp": "2026-11-26T15:45:00Z",
                                              "traceId": "trace-12345",
                                              "details": [
                                                {
                                                  "field": "window",
                                                  "message": "window must be one of 5m, 15m, 60m"
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an ADMIN (BR-GEN-22)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            )
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<ApiResponse<LiveSystemMetricsResponse>> getLiveMetrics(
            @Valid @ModelAttribute LiveSystemMetricsRequest request) {
        return ResponseEntity.ok(ApiResponse.success(getLiveSystemMetricsUseCase.execute(request)));
    }

    @Operation(
            summary = "List live endpoint metrics",
            description = """
                    Returns every endpoint (HTTP method + route template) that received requests in the last 5, 15 or 60 \
                    completed minutes, with count, requests per minute, latency (avg, p50/p95/p99, max) and errors, as a \
                    page that can be sorted and filtered by any column. Number filters are inclusive min/max pairs \
                    compared against the rounded values shown; a row whose value is empty never matches an active filter. \
                    Built from the in-memory snapshots of the instance serving the request (MON-05). \
                    'meta' holds the paging fields and the time range covered."""
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Endpoint metrics retrieved successfully. A page past the end returns an empty list."
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid window, paging, sort or filter value, or a min greater than its max",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Validation Failed",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Invalid request parameter",
                                              "status": 400,
                                              "timestamp": "2026-11-29T03:00:00Z",
                                              "traceId": "trace-12345",
                                              "details": [
                                                {
                                                  "field": "p95LatencyRangeValid",
                                                  "message": "minP95LatencyMs must not be greater than maxP95LatencyMs"
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an ADMIN (BR-GEN-22)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            )
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/endpoints")
    public ResponseEntity<ApiResponse<List<EndpointMetricsItem>>> listLiveEndpointMetrics(
            @Valid @ModelAttribute LiveEndpointMetricsRequest request) {
        ListLiveEndpointMetricsUseCase.Result result = listLiveEndpointMetricsUseCase.execute(request);
        return ResponseEntity.ok(ApiResponse.success(result.items(), result.meta()));
    }

    @Operation(
            summary = "Get metrics history",
            description = """
                    Returns API performance over any range within the last 30 days, grouped into 1m, 5m, 15m, 1h or 1d \
                    periods (1d follows calendar days in Asia/Ho_Chi_Minh), for the whole system or one method/route. \
                    When interval is omitted it is chosen from the range length (up to 6 h: 1m, 1 day: 5m, 3 days: 15m, \
                    14 days: 1h, longer: 1d) and returned in the response. \
                    Figures add up the stored per-minute summaries of every backend instance. Periods without \
                    traffic are included with zero counts. The current, unfinished minute is never included. \
                    Percentiles are estimated from fixed latency buckets (BR-GEN-26)."""
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Metrics history retrieved successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: missing or malformed parameters (VALIDATION_FAILED), or a range that is "
                            + "reversed, older than 30 days, in the future or would produce more than 1,500 points (INVALID_METRICS_RANGE)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Too many points",
                                    value = """
                                            {
                                              "code": "INVALID_METRICS_RANGE",
                                              "message": "The range would produce more than 1500 points; use a larger interval or a shorter range",
                                              "status": 400,
                                              "timestamp": "2026-11-28T03:00:00Z",
                                              "traceId": "trace-12345"
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an ADMIN (BR-GEN-22)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            )
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/history")
    public ResponseEntity<ApiResponse<MetricsHistoryResponse>> getMetricsHistory(
            @Valid @ModelAttribute MetricsHistoryRequest request) {
        return ResponseEntity.ok(ApiResponse.success(getMetricsHistoryUseCase.execute(request)));
    }

    @Operation(
            summary = "List endpoint metrics history",
            description = """
                    Returns every endpoint (HTTP method + route template) that received requests in a range within the \
                    last 30 days, with count, requests per minute, latency (avg, p50/p95/p99, max) and errors, as a page \
                    that can be sorted and filtered by any column (same paging, sorting and filters as the live list). \
                    Figures add up the stored per-minute summaries of every backend instance. 'from' is rounded down to \
                    its minute and 'to' is cut off at the start of the current minute; 'meta' returns the range used \
                    next to the paging fields (MON-06)."""
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Endpoint metrics history retrieved successfully. A page past the end returns an empty list."
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: missing or malformed from/to, paging, sort or filter values, or a min greater "
                            + "than its max (VALIDATION_FAILED); or a range that is reversed, older than 30 days or starts "
                            + "in the current minute or later (INVALID_METRICS_RANGE)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Range too old",
                                    value = """
                                            {
                                              "code": "INVALID_METRICS_RANGE",
                                              "message": "from must be within the last 30 days",
                                              "status": 400,
                                              "timestamp": "2026-11-29T03:00:00Z",
                                              "traceId": "trace-12345"
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an ADMIN (BR-GEN-22)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
            )
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/history/endpoints")
    public ResponseEntity<ApiResponse<List<EndpointMetricsItem>>> listEndpointMetricsHistory(
            @Valid @ModelAttribute HistoryEndpointMetricsRequest request) {
        ListEndpointMetricsHistoryUseCase.Result result = listEndpointMetricsHistoryUseCase.execute(request);
        return ResponseEntity.ok(ApiResponse.success(result.items(), result.meta()));
    }
}

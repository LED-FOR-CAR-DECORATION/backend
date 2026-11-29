package com.lumintra.backend.monitoring.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Query parameters for the live system metrics view")
public record LiveSystemMetricsRequest(

        @Schema(description = "Time range ending at the latest completed minute", allowableValues = {"5m", "15m", "60m"}, defaultValue = "15m")
        @Pattern(regexp = "^(5m|15m|60m)$", message = "window must be one of 5m, 15m, 60m")
        String window
) {
    public static final String DEFAULT_WINDOW = "15m";

    public LiveSystemMetricsRequest {
        if (window == null || window.isBlank()) {
            window = DEFAULT_WINDOW;
        }
    }
}

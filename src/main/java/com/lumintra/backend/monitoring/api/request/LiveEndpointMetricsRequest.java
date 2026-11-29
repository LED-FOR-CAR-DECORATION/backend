package com.lumintra.backend.monitoring.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** MON-05: endpoint metrics table over the live window, plus paging, sorting and filters. */
@Getter
@Setter
public class LiveEndpointMetricsRequest extends EndpointMetricsListRequest {

    @Schema(description = "Time range ending at the latest completed minute", allowableValues = {"5m", "15m", "60m"}, defaultValue = "15m")
    @Pattern(regexp = "^(5m|15m|60m)$", message = "window must be one of 5m, 15m, 60m")
    private String window = "15m";

    public String getWindow() {
        return window == null || window.isBlank() ? "15m" : window;
    }
}

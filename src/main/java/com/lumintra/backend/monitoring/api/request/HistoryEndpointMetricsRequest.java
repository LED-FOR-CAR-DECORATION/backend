package com.lumintra.backend.monitoring.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;

/** MON-06: endpoint metrics table over a stored history range, plus paging, sorting and filters. */
@Getter
@Setter
public class HistoryEndpointMetricsRequest extends EndpointMetricsListRequest {

    @Schema(description = "Start of the range (ISO-8601 with offset), within the last 30 days. Rounded down to the start of its minute.",
            example = "2026-11-28T00:00:00+07:00", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "from is required")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;

    @Schema(description = "End of the range (ISO-8601 with offset), exclusive. Times after the current minute are cut off.",
            example = "2026-11-29T00:00:00+07:00", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "to is required")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;
}

package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.domain.service.ApiMetricsAccumulator;

/** Accumulated metrics of one endpoint over a range, before formatting. */
public record EndpointTotals(String method, String uri, ApiMetricsAccumulator accumulator) {

    public EndpointTotals(String method, String uri) {
        this(method, uri, new ApiMetricsAccumulator());
    }
}

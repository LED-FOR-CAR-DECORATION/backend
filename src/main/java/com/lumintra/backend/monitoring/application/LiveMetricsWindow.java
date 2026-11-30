package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.domain.model.ApiEndpointMetrics;
import com.lumintra.backend.monitoring.domain.model.MetricSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The in-memory snapshots that fall in a live window (MON-02 AC03, MON-05 AC02).
 * The window ends at the latest completed minute that has a snapshot, so a request made just before
 * the scheduler runs does not count an unrecorded minute as zero traffic. When the instance has run
 * for less than the window, it starts at the earliest snapshot.
 */
record LiveMetricsWindow(Instant start, Instant end, List<MetricSnapshot> snapshots) {

    static LiveMetricsWindow resolve(List<MetricSnapshot> allSnapshots, String windowCode, Instant now) {
        Instant end = allSnapshots.isEmpty()
                ? now.truncatedTo(ChronoUnit.MINUTES)
                : allSnapshots.getLast().bucketStart().plus(1, ChronoUnit.MINUTES);
        Instant requestedStart = end.minus(parseWindow(windowCode));
        List<MetricSnapshot> inWindow = allSnapshots.stream()
                .filter(snapshot -> !snapshot.bucketStart().isBefore(requestedStart))
                .toList();
        Instant start = inWindow.isEmpty() ? end : inWindow.getFirst().bucketStart();
        return new LiveMetricsWindow(start, end, inWindow);
    }

    static Duration parseWindow(String window) {
        return switch (window == null ? "" : window) {
            case "5m" -> Duration.ofMinutes(5);
            case "60m" -> Duration.ofMinutes(60);
            default -> Duration.ofMinutes(15);
        };
    }

    long minutes() {
        return Duration.between(start, end).toMinutes();
    }

    /** Metrics added up per endpoint across the window's snapshots, in first-seen order. */
    List<EndpointTotals> perEndpoint() {
        Map<String, EndpointTotals> totals = new LinkedHashMap<>();
        for (MetricSnapshot snapshot : snapshots) {
            for (ApiEndpointMetrics metrics : snapshot.endpoints()) {
                totals.computeIfAbsent(metrics.httpMethod() + " " + metrics.uriTemplate(),
                                ignored -> new EndpointTotals(metrics.httpMethod(), metrics.uriTemplate()))
                        .accumulator().add(metrics);
            }
        }
        return List.copyOf(totals.values());
    }
}

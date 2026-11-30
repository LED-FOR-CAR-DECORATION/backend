package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.api.request.HistoryEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsListMeta;
import com.lumintra.backend.monitoring.domain.service.ApiMetricsAccumulator;
import com.lumintra.backend.monitoring.infrastructure.persistence.repository.ApiMetricBucketQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.lumintra.backend.monitoring.application.MetricsFormat.toDisplayTime;

/**
 * MON-06: every endpoint's performance over a range within the last 30 days, as a filtered, sorted
 * page. The database adds up the stored buckets of all instances into one row per endpoint;
 * percentiles, filters, sorting and paging are applied afterwards.
 */
@Service
@RequiredArgsConstructor
public class ListEndpointMetricsHistoryUseCase {

    private final ApiMetricBucketQueryRepository queryRepository;

    public record Result(List<EndpointMetricsItem> items, EndpointMetricsListMeta meta) {
    }

    public Result execute(HistoryEndpointMetricsRequest request) {
        return executeAt(request, Instant.now());
    }

    public Result executeAt(HistoryEndpointMetricsRequest request, Instant now) {
        MetricsHistoryRange range = MetricsHistoryRange.validate(
                request.getFrom().toInstant(), request.getTo().toInstant(), now != null ? now : Instant.now());
        // Buckets start on whole minutes, so the minute containing 'from' is included in full.
        Instant start = range.from().truncatedTo(ChronoUnit.MINUTES);
        Instant end = range.end();

        // Method filtering happens in the table, which supports several methods at once.
        List<EndpointTotals> totals = queryRepository.findEndpointTotals(start, end, null).stream()
                .map(metrics -> new EndpointTotals(
                        metrics.httpMethod(), metrics.uriTemplate(), new ApiMetricsAccumulator().add(metrics)))
                .toList();

        EndpointMetricsTable.Page page = EndpointMetricsTable.build(
                totals, Duration.between(start, end).toMinutes(), request);
        return new Result(page.items(), new EndpointMetricsListMeta(
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext(),
                page.hasPrevious(),
                toDisplayTime(start),
                toDisplayTime(end)));
    }
}

package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.api.request.LiveEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsListMeta;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

import static com.lumintra.backend.monitoring.application.MetricsFormat.toDisplayTime;

/**
 * MON-05: every endpoint's traffic, latency and errors over the live window, as a filtered, sorted
 * page. Built only from the in-memory snapshots of the instance serving the request.
 */
@Service
@RequiredArgsConstructor
public class ListLiveEndpointMetricsUseCase {

    private final MetricSnapshotBuffer buffer;

    public record Result(List<EndpointMetricsItem> items, EndpointMetricsListMeta meta) {
    }

    public Result execute(LiveEndpointMetricsRequest request) {
        return executeAt(request, Instant.now());
    }

    public Result executeAt(LiveEndpointMetricsRequest request, Instant now) {
        LiveMetricsWindow window = LiveMetricsWindow.resolve(buffer.getAll(), request.getWindow(), now != null ? now : Instant.now());
        EndpointMetricsTable.Page page = EndpointMetricsTable.build(window.perEndpoint(), window.minutes(), request);
        return new Result(page.items(), new EndpointMetricsListMeta(
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext(),
                page.hasPrevious(),
                toDisplayTime(window.start()),
                toDisplayTime(window.end())));
    }
}

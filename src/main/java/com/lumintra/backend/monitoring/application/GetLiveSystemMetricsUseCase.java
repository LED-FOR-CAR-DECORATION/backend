package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.api.request.LiveSystemMetricsRequest;
import com.lumintra.backend.monitoring.api.response.LiveSystemMetricsResponse;
import com.lumintra.backend.monitoring.domain.model.ApiEndpointMetrics;
import com.lumintra.backend.monitoring.domain.model.MetricSnapshot;
import com.lumintra.backend.monitoring.domain.model.SystemComponentsStatus;
import com.lumintra.backend.monitoring.domain.service.ApiMetricsAccumulator;
import com.lumintra.backend.monitoring.domain.service.SystemComponentsProbe;
import com.lumintra.backend.monitoring.infrastructure.metrics.MonitoringInstanceId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;

import static com.lumintra.backend.monitoring.application.MetricsFormat.round;
import static com.lumintra.backend.monitoring.application.MetricsFormat.roundOrZero;
import static com.lumintra.backend.monitoring.application.MetricsFormat.toDisplayTime;

/**
 * MON-02: builds the live metrics view from the in-memory snapshots of MON-01 (no database queries)
 * plus the current component health. The per-endpoint table is served separately by MON-05.
 */
@Service
public class GetLiveSystemMetricsUseCase {

    private final MetricSnapshotBuffer buffer;
    private final MonitoringInstanceId instanceId;
    private final SystemComponentsProbe componentsProbe;
    private final Instant instanceStartedAt;

    @Autowired
    public GetLiveSystemMetricsUseCase(
            MetricSnapshotBuffer buffer,
            MonitoringInstanceId instanceId,
            SystemComponentsProbe componentsProbe) {
        this(buffer, instanceId, componentsProbe,
                Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()));
    }

    public GetLiveSystemMetricsUseCase(
            MetricSnapshotBuffer buffer,
            MonitoringInstanceId instanceId,
            SystemComponentsProbe componentsProbe,
            Instant instanceStartedAt) {
        this.buffer = buffer;
        this.instanceId = instanceId;
        this.componentsProbe = componentsProbe;
        this.instanceStartedAt = instanceStartedAt;
    }

    public LiveSystemMetricsResponse execute(LiveSystemMetricsRequest request) {
        return executeAt(request, Instant.now());
    }

    public LiveSystemMetricsResponse executeAt(LiveSystemMetricsRequest request, Instant now) {
        Instant generatedAt = now != null ? now : Instant.now();
        LiveMetricsWindow window = LiveMetricsWindow.resolve(buffer.getAll(), request.window(), generatedAt);

        ApiMetricsAccumulator overall = new ApiMetricsAccumulator();
        for (MetricSnapshot snapshot : window.snapshots()) {
            for (ApiEndpointMetrics metrics : snapshot.endpoints()) {
                overall.add(metrics);
            }
        }
        long minutes = window.minutes();
        double requestsPerMinute = minutes > 0 ? (double) overall.requestCount() / minutes : 0.0;

        return new LiveSystemMetricsResponse(
                toDisplayTime(generatedAt),
                new LiveSystemMetricsResponse.WindowInfo(toDisplayTime(window.start()), toDisplayTime(window.end())),
                new LiveSystemMetricsResponse.InstanceInfo(
                        instanceId.value(),
                        toDisplayTime(instanceStartedAt),
                        Math.max(0, Duration.between(instanceStartedAt, generatedAt).toSeconds())),
                new LiveSystemMetricsResponse.Overview(
                        overall.requestCount(),
                        roundOrZero(requestsPerMinute, 1),
                        round(overall.avgLatencyMs(), 1),
                        round(overall.percentileLatencyMs(0.50), 1),
                        round(overall.percentileLatencyMs(0.95), 1),
                        round(overall.percentileLatencyMs(0.99), 1),
                        round(overall.maxLatencyMs(), 1),
                        overall.clientErrorCount(),
                        overall.serverErrorCount(),
                        round(overall.errorRate(), 4)),
                toComponents(componentsProbe.probe())
        );
    }

    private static LiveSystemMetricsResponse.Components toComponents(SystemComponentsStatus status) {
        SystemComponentsStatus.Database db = status.db();
        SystemComponentsStatus.Jvm jvm = status.jvm();
        return new LiveSystemMetricsResponse.Components(
                new LiveSystemMetricsResponse.DbStatus(
                        db.status(), db.activeConnections(), db.idleConnections(), db.pendingConnections()),
                new LiveSystemMetricsResponse.RedisStatus(status.redis().status()),
                new LiveSystemMetricsResponse.JvmStatus(
                        round(jvm.heapUsedMb(), 1), round(jvm.heapMaxMb(), 1), jvm.threadsLive(), round(jvm.cpuUsage(), 4)));
    }
}

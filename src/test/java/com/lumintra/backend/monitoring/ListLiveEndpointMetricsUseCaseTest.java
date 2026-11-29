package com.lumintra.backend.monitoring;

import com.lumintra.backend.monitoring.api.request.LiveEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.application.ListLiveEndpointMetricsUseCase;
import com.lumintra.backend.monitoring.application.MetricSnapshotBuffer;
import com.lumintra.backend.monitoring.domain.model.ApiEndpointMetrics;
import com.lumintra.backend.monitoring.domain.model.LatencyBuckets;
import com.lumintra.backend.monitoring.domain.model.MetricSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class ListLiveEndpointMetricsUseCaseTest {

    /** Latest snapshot covers 15:59; now is a few seconds after it was taken. */
    private static final Instant NOW = Instant.parse("2026-11-26T16:00:05Z");

    private MetricSnapshotBuffer buffer;
    private ListLiveEndpointMetricsUseCase useCase;

    @BeforeEach
    void setUp() {
        buffer = new MetricSnapshotBuffer();
        useCase = new ListLiveEndpointMetricsUseCase(buffer);
    }

    @Test
    @DisplayName("UTCID01 [N]: AC02/AC04 every endpoint in the window is listed with all columns, merged across minutes")
    void allEndpointsListed_withAllColumns() {
        addSnapshot(58, endpoint("GET", "/api/orders", 4, 1, 0, 400.0, 150.0, 3));
        addSnapshot(59,
                endpoint("GET", "/api/orders", 6, 0, 3, 600.0, 180.0, 3),
                endpoint("POST", "/api/cart/items", 2, 0, 0, 40.0, 30.0, 1));

        ListLiveEndpointMetricsUseCase.Result result = useCase.executeAt(request(r -> r.setWindow("5m")), NOW);

        assertThat(result.items()).hasSize(2);
        EndpointMetricsItem orders = result.items().getFirst();
        assertThat(orders).isEqualTo(new EndpointMetricsItem(
                "GET", "/api/orders", 10, 5.0, 100.0, 180.0, 180.0, 180.0, 180.0, 1, 3, 0.3));
        assertThat(result.items().get(1).p50LatencyMs()).isEqualTo(30.0);
    }

    @Test
    @DisplayName("UTCID02 [N]: AC02 only snapshots in the window count, and meta carries the covered range in Asia/Ho_Chi_Minh")
    void window_limitsSnapshots_andMetaHasRange() {
        addSnapshot(40, endpoint("GET", "/api/old", 9, 0, 0, 90.0, 10.0, 0));
        addSnapshot(57, endpoint("GET", "/api/orders", 3, 0, 0, 30.0, 10.0, 0));
        addSnapshot(59, endpoint("GET", "/api/orders", 3, 0, 0, 30.0, 10.0, 0));

        ListLiveEndpointMetricsUseCase.Result result = useCase.executeAt(request(r -> r.setWindow("5m")), NOW);

        assertThat(uris(result)).containsExactly("/api/orders");
        assertThat(result.items().getFirst().count()).isEqualTo(6);
        assertThat(result.meta().from()).isEqualTo(OffsetDateTime.parse("2026-11-26T22:57:00+07:00"));
        assertThat(result.meta().to()).isEqualTo(OffsetDateTime.parse("2026-11-26T23:00:00+07:00"));
        // 6 requests over the 3 minutes since the earliest snapshot in the window
        assertThat(result.items().getFirst().requestsPerMinute()).isEqualTo(2.0);
    }

    @Test
    @DisplayName("UTCID03 [B]: AC02 with no snapshots the list is empty and meta reports zero elements")
    void noSnapshots_emptyPage() {
        ListLiveEndpointMetricsUseCase.Result result = useCase.executeAt(request(r -> { }), NOW);

        assertThat(result.items()).isEmpty();
        assertThat(result.meta().totalElements()).isZero();
        assertThat(result.meta().totalPages()).isZero();
        assertThat(result.meta().hasNext()).isFalse();
        assertThat(result.meta().hasPrevious()).isFalse();
    }

    @Test
    @DisplayName("UTCID04 [N]: AC05 the default sort is p95 latency, highest first")
    void defaultSort_p95Desc() {
        seedThree();

        assertThat(uris(useCase.executeAt(request(r -> { }), NOW))).containsExactly("/api/slow", "/api/medium", "/api/fast");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "count, DESC, /api/fast|/api/medium|/api/slow",
            "count, ASC, /api/slow|/api/medium|/api/fast",
            "requestsPerMinute, DESC, /api/fast|/api/medium|/api/slow",
            "avgLatencyMs, DESC, /api/slow|/api/medium|/api/fast",
            "avgLatencyMs, asc, /api/fast|/api/medium|/api/slow",
            "p50LatencyMs, DESC, /api/slow|/api/medium|/api/fast",
            "p99LatencyMs, ASC, /api/fast|/api/medium|/api/slow",
            "maxLatencyMs, DESC, /api/slow|/api/medium|/api/fast",
            "clientErrors, DESC, /api/medium|/api/fast|/api/slow",
            "serverErrors, DESC, /api/fast|/api/slow|/api/medium",
            "errorRate, DESC, /api/slow|/api/fast|/api/medium",
            "uri, ASC, /api/fast|/api/medium|/api/slow",
            "uri, DESC, /api/slow|/api/medium|/api/fast",
            "method, ASC, /api/medium|/api/fast|/api/slow"
    })
    @DisplayName("UTCID05 [N]: AC05 every column can be sorted in either direction; ties go to the busier endpoint")
    void sortByEveryColumn(String sortBy, String direction, String expected) {
        seedThree();

        List<String> uris = uris(useCase.executeAt(request(r -> {
            r.setSortBy(sortBy);
            r.setSortDirection(direction);
        }), NOW));

        assertThat(uris).containsExactly(expected.split("\\|"));
    }

    @Test
    @DisplayName("UTCID06 [N]: AC03 paging returns the requested slice with correct meta; a page past the end is empty")
    void paging() {
        for (int i = 1; i <= 5; i++) {
            addSnapshot(59, endpoint("GET", "/api/e" + i, i, 0, 0, i * 10.0, 10.0, 0));
        }

        ListLiveEndpointMetricsUseCase.Result second = useCase.executeAt(request(r -> {
            r.setSortBy("count");
            r.setSize(2);
            r.setPage(1);
        }), NOW);
        assertThat(uris(second)).containsExactly("/api/e3", "/api/e2");
        assertThat(second.meta().page()).isEqualTo(1);
        assertThat(second.meta().size()).isEqualTo(2);
        assertThat(second.meta().totalElements()).isEqualTo(5);
        assertThat(second.meta().totalPages()).isEqualTo(3);
        assertThat(second.meta().hasNext()).isTrue();
        assertThat(second.meta().hasPrevious()).isTrue();

        ListLiveEndpointMetricsUseCase.Result last = useCase.executeAt(request(r -> {
            r.setSortBy("count");
            r.setSize(2);
            r.setPage(2);
        }), NOW);
        assertThat(uris(last)).containsExactly("/api/e1");
        assertThat(last.meta().hasNext()).isFalse();

        ListLiveEndpointMetricsUseCase.Result beyond = useCase.executeAt(request(r -> {
            r.setSize(2);
            r.setPage(9);
        }), NOW);
        assertThat(beyond.items()).isEmpty();
        assertThat(beyond.meta().totalElements()).isEqualTo(5);
    }

    @Test
    @DisplayName("UTCID07 [N]: AC06 method filters allow several methods; uri filter is a case-insensitive contains match")
    void textFilters() {
        addSnapshot(59,
                endpoint("GET", "/api/orders/{id}", 1, 0, 0, 10.0, 10.0, 0),
                endpoint("POST", "/api/orders/checkout", 1, 0, 0, 10.0, 10.0, 0),
                endpoint("DELETE", "/api/cart/items", 1, 0, 0, 10.0, 10.0, 0),
                endpoint("GET", "/api/store/products", 1, 0, 0, 10.0, 10.0, 0));

        assertThat(uris(useCase.executeAt(request(r -> {
            r.setSortBy("uri");
            r.setSortDirection("ASC");
            r.setMethod(List.of("GET", "DELETE"));
        }), NOW))).containsExactly("/api/cart/items", "/api/orders/{id}", "/api/store/products");

        assertThat(uris(useCase.executeAt(request(r -> {
            r.setSortBy("uri");
            r.setSortDirection("ASC");
            r.setUri("ORDERS");
        }), NOW))).containsExactly("/api/orders/checkout", "/api/orders/{id}");
    }

    @Test
    @DisplayName("UTCID08 [B]: AC07 number filters are inclusive at both ends")
    void numberFilters_inclusive() {
        seedThree();

        assertThat(uris(useCase.executeAt(request(r -> {
            r.setMinCount(5L);
            r.setMaxCount(9L);
        }), NOW))).containsExactlyInAnyOrder("/api/fast", "/api/medium");

        assertThat(uris(useCase.executeAt(request(r -> r.setMinP95LatencyMs(150.0)), NOW)))
                .containsExactly("/api/slow", "/api/medium");
        assertThat(uris(useCase.executeAt(request(r -> r.setMaxP95LatencyMs(150.0)), NOW)))
                .containsExactly("/api/medium", "/api/fast");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "requestsPerMinute, /api/fast",
            "avgLatencyMs, /api/slow",
            "p50LatencyMs, /api/slow",
            "p99LatencyMs, /api/slow",
            "maxLatencyMs, /api/slow",
            "clientErrors, /api/medium",
            "serverErrors, /api/slow|/api/fast",
            "errorRate, /api/slow"
    })
    @DisplayName("UTCID09 [N]: AC07 every number column has a min filter")
    void minFilterOnEveryColumn(String column, String expected) {
        seedThree();

        Consumer<LiveEndpointMetricsRequest> filter = switch (column) {
            case "requestsPerMinute" -> r -> r.setMinRequestsPerMinute(9.0);
            case "avgLatencyMs" -> r -> r.setMinAvgLatencyMs(800.0);
            case "p50LatencyMs" -> r -> r.setMinP50LatencyMs(800.0);
            case "p99LatencyMs" -> r -> r.setMinP99LatencyMs(800.0);
            case "maxLatencyMs" -> r -> r.setMinMaxLatencyMs(800.0);
            case "clientErrors" -> r -> r.setMinClientErrors(2L);
            case "serverErrors" -> r -> r.setMinServerErrors(1L);
            default -> r -> r.setMinErrorRate(0.5);
        };

        assertThat(uris(useCase.executeAt(request(filter), NOW))).containsExactly(expected.split("\\|"));
    }

    @Test
    @DisplayName("UTCID10 [B]: AC07 filters combine with AND and compare against the rounded values returned")
    void filters_combineAndUseRoundedValues() {
        // avg = 100 / 3 = 33.333... -> returned as 33.3
        addSnapshot(59,
                endpoint("GET", "/api/a", 3, 0, 0, 100.0, 50.0, 1),
                endpoint("POST", "/api/b", 3, 0, 0, 100.0, 50.0, 1));

        assertThat(uris(useCase.executeAt(request(r -> r.setMaxAvgLatencyMs(33.3)), NOW))).hasSize(2);
        assertThat(uris(useCase.executeAt(request(r -> {
            r.setMaxAvgLatencyMs(33.3);
            r.setMethod(List.of("POST"));
        }), NOW))).containsExactly("/api/b");
    }

    /** fast: busy and quick; medium: client errors; slow: rare, slow and failing. */
    private void seedThree() {
        addSnapshot(59,
                endpoint("GET", "/api/fast", 9, 1, 1, 90.0, 10.0, 0),
                endpoint("DELETE", "/api/medium", 5, 2, 0, 500.0, 150.0, 3),
                endpoint("PUT", "/api/slow", 1, 0, 1, 900.0, 900.0, 7));
    }

    private void addSnapshot(int minuteOfHour, ApiEndpointMetrics... endpoints) {
        Instant bucketStart = Instant.parse("2026-11-26T15:00:00Z").plusSeconds(60L * minuteOfHour);
        buffer.add(new MetricSnapshot(bucketStart, bucketStart.plusSeconds(60), List.of(endpoints)));
    }

    private static ApiEndpointMetrics endpoint(String method, String uri, long count, long client, long server,
                                               double totalMs, double maxMs, int slot) {
        long[] slots = new long[LatencyBuckets.SLOT_COUNT];
        slots[slot] = count;
        return new ApiEndpointMetrics(method, uri, count, client, server, totalMs, maxMs, slots);
    }

    private static LiveEndpointMetricsRequest request(Consumer<LiveEndpointMetricsRequest> customizer) {
        LiveEndpointMetricsRequest request = new LiveEndpointMetricsRequest();
        customizer.accept(request);
        return request;
    }

    private static List<String> uris(ListLiveEndpointMetricsUseCase.Result result) {
        return result.items().stream().map(EndpointMetricsItem::uri).toList();
    }
}

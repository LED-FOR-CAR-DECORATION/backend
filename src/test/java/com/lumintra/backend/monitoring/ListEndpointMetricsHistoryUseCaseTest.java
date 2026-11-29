package com.lumintra.backend.monitoring;

import com.lumintra.backend.monitoring.api.request.HistoryEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.application.ListEndpointMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.domain.model.ApiEndpointMetrics;
import com.lumintra.backend.monitoring.domain.model.LatencyBuckets;
import com.lumintra.backend.monitoring.infrastructure.persistence.repository.ApiMetricBucketQueryRepository;
import com.lumintra.backend.shared.exception.monitoring.InvalidMetricsRangeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListEndpointMetricsHistoryUseCaseTest {

    /** 2026-11-29 10:30:20 in Vietnam. */
    private static final Instant NOW = Instant.parse("2026-11-29T03:30:20Z");
    private static final Instant FROM = Instant.parse("2026-11-29T01:30:00Z");
    private static final Instant TO = Instant.parse("2026-11-29T03:30:00Z");

    @Mock
    private ApiMetricBucketQueryRepository queryRepository;

    private ListEndpointMetricsHistoryUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ListEndpointMetricsHistoryUseCase(queryRepository);
    }

    @Test
    @DisplayName("UTCID01 [N]: AC03/AC04 per-endpoint totals become rows with all columns; requests per minute uses the minutes in the range")
    void rowsBuiltFromEndpointTotals() {
        when(queryRepository.findEndpointTotals(FROM, TO, null)).thenReturn(List.of(
                endpoint("GET", "/api/orders/{id}", 240, 2, 12, 24_000.0, 1_800.0, 6),
                endpoint("POST", "/api/cart/items", 60, 0, 0, 1_200.0, 40.0, 1)));

        ListEndpointMetricsHistoryUseCase.Result result = useCase.executeAt(request(FROM, TO, r -> { }), NOW);

        assertThat(result.items()).containsExactly(
                new EndpointMetricsItem("GET", "/api/orders/{id}", 240, 2.0, 100.0, 750.0, 750.0, 750.0, 1800.0, 2, 12, 0.05),
                new EndpointMetricsItem("POST", "/api/cart/items", 60, 0.5, 20.0, 40.0, 40.0, 40.0, 40.0, 0, 0, 0.0));
    }

    @Test
    @DisplayName("UTCID02 [N]: AC02/AC05 'from' is rounded down to its minute, 'to' is cut at the current minute, and meta returns the range in Asia/Ho_Chi_Minh")
    void rangeRoundedAndCut_metaHasRange() {
        Instant currentMinute = Instant.parse("2026-11-29T03:30:00Z");
        when(queryRepository.findEndpointTotals(FROM, currentMinute, null)).thenReturn(List.of());

        ListEndpointMetricsHistoryUseCase.Result result = useCase.executeAt(
                request(FROM.plusSeconds(42), Instant.parse("2026-11-30T00:00:00Z"), r -> { }), NOW);

        assertThat(result.meta().from()).isEqualTo(OffsetDateTime.parse("2026-11-29T08:30:00+07:00"));
        assertThat(result.meta().to()).isEqualTo(OffsetDateTime.parse("2026-11-29T10:30:00+07:00"));
        assertThat(result.items()).isEmpty();
        assertThat(result.meta().totalElements()).isZero();
    }

    @Test
    @DisplayName("UTCID03 [N]: AC04 the method filter is applied to the rows (several methods allowed), not pushed into the query")
    void methodFilterAppliedInTable() {
        when(queryRepository.findEndpointTotals(any(), any(), isNull())).thenReturn(List.of(
                endpoint("GET", "/api/a", 3, 0, 0, 30.0, 10.0, 0),
                endpoint("POST", "/api/b", 3, 0, 0, 30.0, 10.0, 0),
                endpoint("DELETE", "/api/c", 3, 0, 0, 30.0, 10.0, 0)));

        ListEndpointMetricsHistoryUseCase.Result result = useCase.executeAt(request(FROM, TO, r -> {
            r.setMethod(List.of("GET", "DELETE"));
            r.setSortBy("uri");
            r.setSortDirection("ASC");
        }), NOW);

        assertThat(result.items()).extracting(EndpointMetricsItem::uri).containsExactly("/api/a", "/api/c");
    }

    @Test
    @DisplayName("UTCID04 [N]: AC04 sorting, number filters and paging work as in the live list")
    void sortFilterAndPage() {
        when(queryRepository.findEndpointTotals(any(), any(), isNull())).thenReturn(List.of(
                endpoint("GET", "/api/e1", 10, 0, 0, 100.0, 10.0, 0),
                endpoint("GET", "/api/e2", 20, 0, 0, 200.0, 10.0, 0),
                endpoint("GET", "/api/e3", 30, 0, 0, 300.0, 10.0, 0),
                endpoint("GET", "/api/e4", 40, 0, 0, 400.0, 10.0, 0)));

        ListEndpointMetricsHistoryUseCase.Result result = useCase.executeAt(request(FROM, TO, r -> {
            r.setSortBy("count");
            r.setMinCount(20L);
            r.setSize(2);
            r.setPage(1);
        }), NOW);

        assertThat(result.items()).extracting(EndpointMetricsItem::uri).containsExactly("/api/e2");
        assertThat(result.meta().totalElements()).isEqualTo(3);
        assertThat(result.meta().totalPages()).isEqualTo(2);
        assertThat(result.meta().hasNext()).isFalse();
        assertThat(result.meta().hasPrevious()).isTrue();
    }

    @Test
    @DisplayName("UTCID05 [A]: AC02 from not before to is rejected with INVALID_METRICS_RANGE")
    void fromNotBeforeTo_rejected() {
        assertThatThrownBy(() -> useCase.executeAt(request(TO, TO, r -> { }), NOW))
                .isInstanceOf(InvalidMetricsRangeException.class)
                .hasMessage("from must be before to");
        verifyNoInteractions(queryRepository);
    }

    @Test
    @DisplayName("UTCID06 [A]: AC02 from older than 30 days is rejected; exactly 30 days is allowed")
    void fromOlderThan30Days_rejected() {
        Instant thirtyDaysAgo = NOW.minusSeconds(30L * 24 * 3600);

        assertThatThrownBy(() -> useCase.executeAt(request(thirtyDaysAgo.minusSeconds(1), TO, r -> { }), NOW))
                .isInstanceOf(InvalidMetricsRangeException.class)
                .hasMessage("from must be within the last 30 days");

        when(queryRepository.findEndpointTotals(any(), any(), isNull())).thenReturn(List.of());
        assertThat(useCase.executeAt(request(thirtyDaysAgo, TO, r -> { }), NOW).items()).isEmpty();
    }

    @Test
    @DisplayName("UTCID07 [A]: AC02 a range starting in the current minute or later is rejected")
    void fromInCurrentMinute_rejected() {
        assertThatThrownBy(() -> useCase.executeAt(
                request(Instant.parse("2026-11-29T03:30:05Z"), Instant.parse("2026-11-29T04:00:00Z"), r -> { }), NOW))
                .isInstanceOf(InvalidMetricsRangeException.class)
                .hasMessage("from must be before the current minute");
        verifyNoInteractions(queryRepository);
    }

    @Test
    @DisplayName("UTCID08 [B]: AC02 a long range is accepted because no chart points are produced")
    void longRange_noPointLimit() {
        when(queryRepository.findEndpointTotals(any(), any(), isNull()))
                .thenReturn(List.of(endpoint("GET", "/api/a", 43_200, 0, 0, 432_000.0, 10.0, 0)));

        // 30 days at minute precision would be 43,200 chart points; the list has no such limit
        ListEndpointMetricsHistoryUseCase.Result result = useCase.executeAt(
                request(NOW.minusSeconds(30L * 24 * 3600), TO, r -> { }), NOW);

        assertThat(result.items()).singleElement().extracting(EndpointMetricsItem::requestsPerMinute).isEqualTo(1.0);
    }

    private static HistoryEndpointMetricsRequest request(Instant from, Instant to, Consumer<HistoryEndpointMetricsRequest> customizer) {
        HistoryEndpointMetricsRequest request = new HistoryEndpointMetricsRequest();
        request.setFrom(from.atOffset(ZoneOffset.ofHours(7)));
        request.setTo(to.atOffset(ZoneOffset.ofHours(7)));
        customizer.accept(request);
        return request;
    }

    private static ApiEndpointMetrics endpoint(String method, String uri, long count, long client, long server,
                                               double totalMs, double maxMs, int slot) {
        long[] slots = new long[LatencyBuckets.SLOT_COUNT];
        slots[slot] = count;
        return new ApiEndpointMetrics(method, uri, count, client, server, totalMs, maxMs, slots);
    }
}

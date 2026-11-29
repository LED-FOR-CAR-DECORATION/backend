package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.monitoring.api.request.EndpointMetricsListRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.domain.service.ApiMetricsAccumulator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.lumintra.backend.monitoring.application.MetricsFormat.round;
import static com.lumintra.backend.monitoring.application.MetricsFormat.roundOrZero;

/**
 * Turns per-endpoint totals into a filtered, sorted page of table rows (MON-05/MON-06).
 * Runs in memory after aggregation because percentiles only exist once latency buckets are added up;
 * there is one row per endpoint, so the list stays small.
 */
final class EndpointMetricsTable {

    private static final Map<String, Function<EndpointMetricsItem, ? extends Comparable<?>>> COLUMNS = Map.ofEntries(
            Map.entry("method", EndpointMetricsItem::method),
            Map.entry("uri", EndpointMetricsItem::uri),
            Map.entry("count", EndpointMetricsItem::count),
            Map.entry("requestsPerMinute", EndpointMetricsItem::requestsPerMinute),
            Map.entry("avgLatencyMs", EndpointMetricsItem::avgLatencyMs),
            Map.entry("p50LatencyMs", EndpointMetricsItem::p50LatencyMs),
            Map.entry("p95LatencyMs", EndpointMetricsItem::p95LatencyMs),
            Map.entry("p99LatencyMs", EndpointMetricsItem::p99LatencyMs),
            Map.entry("maxLatencyMs", EndpointMetricsItem::maxLatencyMs),
            Map.entry("clientErrors", EndpointMetricsItem::clientErrors),
            Map.entry("serverErrors", EndpointMetricsItem::serverErrors),
            Map.entry("errorRate", EndpointMetricsItem::errorRate));

    /** Ties go to the busier endpoint, then alphabetical uri and method, so pages are stable. */
    private static final Comparator<EndpointMetricsItem> TIE_BREAK = Comparator
            .comparingLong(EndpointMetricsItem::count).reversed()
            .thenComparing(EndpointMetricsItem::uri)
            .thenComparing(EndpointMetricsItem::method);

    private EndpointMetricsTable() {
    }

    record Page(List<EndpointMetricsItem> items, int page, int size, long totalElements, int totalPages) {
        boolean hasNext() {
            return page + 1 < totalPages;
        }

        boolean hasPrevious() {
            return page > 0 && totalElements > 0;
        }
    }

    static Page build(List<EndpointTotals> totals, long minutes, EndpointMetricsListRequest request) {
        Predicate<EndpointMetricsItem> filter = filterFor(request);
        List<EndpointMetricsItem> rows = totals.stream()
                .filter(endpoint -> endpoint.accumulator().requestCount() > 0)
                .map(endpoint -> toItem(endpoint, minutes))
                .filter(filter)
                .sorted(comparatorFor(request.getSortBy(), "ASC".equals(request.getSortDirection())))
                .toList();

        int page = request.getPage();
        int size = request.getSize();
        int totalPages = (int) Math.ceil((double) rows.size() / size);
        long first = (long) page * size;
        List<EndpointMetricsItem> content = first >= rows.size()
                ? List.of()
                : rows.subList((int) first, (int) Math.min(first + size, rows.size()));
        return new Page(content, page, size, rows.size(), totalPages);
    }

    static EndpointMetricsItem toItem(EndpointTotals endpoint, long minutes) {
        ApiMetricsAccumulator acc = endpoint.accumulator();
        double requestsPerMinute = minutes > 0 ? (double) acc.requestCount() / minutes : 0.0;
        return new EndpointMetricsItem(
                endpoint.method(),
                endpoint.uri(),
                acc.requestCount(),
                roundOrZero(requestsPerMinute, 1),
                round(acc.avgLatencyMs(), 1),
                round(acc.percentileLatencyMs(0.50), 1),
                round(acc.percentileLatencyMs(0.95), 1),
                round(acc.percentileLatencyMs(0.99), 1),
                round(acc.maxLatencyMs(), 1),
                acc.clientErrorCount(),
                acc.serverErrorCount(),
                round(acc.errorRate(), 4));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Comparator<EndpointMetricsItem> comparatorFor(String sortBy, boolean ascending) {
        Function<EndpointMetricsItem, Comparable> key = (Function) COLUMNS.getOrDefault(sortBy, COLUMNS.get("p95LatencyMs"));
        Comparator<Comparable> order = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return Comparator.comparing(key, Comparator.nullsLast(order)).thenComparing(TIE_BREAK);
    }

    private static Predicate<EndpointMetricsItem> filterFor(EndpointMetricsListRequest request) {
        List<Predicate<EndpointMetricsItem>> filters = new ArrayList<>();

        if (request.getMethod() != null && !request.getMethod().isEmpty()) {
            Set<String> methods = Set.copyOf(request.getMethod());
            filters.add(item -> methods.contains(item.method()));
        }
        if (request.getUri() != null) {
            String needle = request.getUri().toLowerCase(Locale.ROOT);
            filters.add(item -> item.uri() != null && item.uri().toLowerCase(Locale.ROOT).contains(needle));
        }
        range(filters, item -> (double) item.count(), request.getMinCount(), request.getMaxCount());
        range(filters, EndpointMetricsItem::requestsPerMinute, request.getMinRequestsPerMinute(), request.getMaxRequestsPerMinute());
        range(filters, EndpointMetricsItem::avgLatencyMs, request.getMinAvgLatencyMs(), request.getMaxAvgLatencyMs());
        range(filters, EndpointMetricsItem::p50LatencyMs, request.getMinP50LatencyMs(), request.getMaxP50LatencyMs());
        range(filters, EndpointMetricsItem::p95LatencyMs, request.getMinP95LatencyMs(), request.getMaxP95LatencyMs());
        range(filters, EndpointMetricsItem::p99LatencyMs, request.getMinP99LatencyMs(), request.getMaxP99LatencyMs());
        range(filters, EndpointMetricsItem::maxLatencyMs, request.getMinMaxLatencyMs(), request.getMaxMaxLatencyMs());
        range(filters, item -> (double) item.clientErrors(), request.getMinClientErrors(), request.getMaxClientErrors());
        range(filters, item -> (double) item.serverErrors(), request.getMinServerErrors(), request.getMaxServerErrors());
        range(filters, EndpointMetricsItem::errorRate, request.getMinErrorRate(), request.getMaxErrorRate());

        return filters.stream().reduce(item -> true, Predicate::and);
    }

    /** Adds an inclusive min/max filter; a row whose value is null never matches an active filter. */
    private static void range(List<Predicate<EndpointMetricsItem>> filters, Function<EndpointMetricsItem, Double> value,
                              Number min, Number max) {
        if (min == null && max == null) {
            return;
        }
        filters.add(item -> {
            Double actual = value.apply(item);
            if (actual == null) {
                return false;
            }
            return (min == null || actual >= min.doubleValue()) && (max == null || actual <= max.doubleValue());
        });
    }
}

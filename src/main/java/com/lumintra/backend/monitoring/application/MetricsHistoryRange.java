package com.lumintra.backend.monitoring.application;

import com.lumintra.backend.shared.exception.monitoring.InvalidMetricsRangeException;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * A validated history range over the stored metric buckets (MON-03 AC02/AC06, MON-06 AC02).
 *
 * @param from start as requested
 * @param end  exclusive end, never later than the start of the current minute (BR-GEN-25)
 */
record MetricsHistoryRange(Instant from, Instant end) {

    /** Stored buckets are deleted after this long (BR-GEN-25). */
    static final Duration RETENTION = Duration.ofDays(30);

    /**
     * @throws InvalidMetricsRangeException when {@code from} is not before {@code to}, is older than
     *                                      30 days, or is not before the current minute
     */
    static MetricsHistoryRange validate(Instant from, Instant to, Instant now) {
        if (!from.isBefore(to)) {
            throw new InvalidMetricsRangeException("from must be before to");
        }
        if (from.isBefore(now.minus(RETENTION))) {
            throw new InvalidMetricsRangeException("from must be within the last 30 days");
        }
        // The current minute is still being recorded, so the range stops at its start.
        Instant currentMinute = now.truncatedTo(ChronoUnit.MINUTES);
        Instant end = to.isBefore(currentMinute) ? to : currentMinute;
        if (!from.isBefore(end)) {
            throw new InvalidMetricsRangeException("from must be before the current minute");
        }
        return new MetricsHistoryRange(from, end);
    }
}

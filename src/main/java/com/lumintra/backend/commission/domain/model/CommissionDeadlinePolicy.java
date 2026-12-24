package com.lumintra.backend.commission.domain.model;

import java.time.Duration;
import java.time.Instant;

/** A commission takes 3 days: 2 for the designer to draw, then 1 for staff to review and have mistakes fixed. */
public final class CommissionDeadlinePolicy {

    public static final Duration DRAWING_WINDOW = Duration.ofDays(2);
    public static final Duration REVIEW_WINDOW = Duration.ofDays(1);

    private CommissionDeadlinePolicy() {
    }

    public static Instant drawingDueAt(Instant startedAt) {
        return startedAt.plus(DRAWING_WINDOW);
    }

    /** Handing in early does not shorten the 3 days; handing in late still leaves staff their full day. */
    public static Instant reviewDueAt(Instant drawingDueAt, Instant submittedAt) {
        Instant start = drawingDueAt != null && drawingDueAt.isAfter(submittedAt) ? drawingDueAt : submittedAt;
        return start.plus(REVIEW_WINDOW);
    }
}

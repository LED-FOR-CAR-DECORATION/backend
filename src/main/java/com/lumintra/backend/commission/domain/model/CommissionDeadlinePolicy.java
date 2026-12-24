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

    /**
     * When the designer must hand in a fix staff asked for: a day before the customer's deadline, which stays as
     * promised, so staff can check it again. With less than two days left, the time left is split evenly instead.
     */
    public static Instant fixDueAt(Instant customerDueAt, Instant rejectedAt) {
        if (!customerDueAt.isAfter(rejectedAt)) {
            return customerDueAt;
        }
        Instant dayBefore = customerDueAt.minus(REVIEW_WINDOW);
        Instant halfway = rejectedAt.plus(Duration.between(rejectedAt, customerDueAt).dividedBy(2));
        return dayBefore.isAfter(halfway) ? dayBefore : halfway;
    }
}

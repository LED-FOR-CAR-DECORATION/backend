package com.lumintra.backend.commission.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class CommissionDeadlinePolicyTest {

    private static final Instant ASSIGNED = Instant.parse("2026-12-20T03:00:00Z");
    private static final Instant DUE = CommissionDeadlinePolicy.drawingDueAt(ASSIGNED);

    @Test
    @DisplayName("N/B: 2 days to draw, and the review ends 3 days after the assignment when handed in on time")
    void threeDaysInTotal() {
        assertThat(DUE).isEqualTo(ASSIGNED.plus(Duration.ofDays(2)));
        assertThat(CommissionDeadlinePolicy.reviewDueAt(DUE, ASSIGNED.plusSeconds(60))).isEqualTo(ASSIGNED.plus(Duration.ofDays(3)));
        assertThat(CommissionDeadlinePolicy.reviewDueAt(DUE, DUE)).isEqualTo(ASSIGNED.plus(Duration.ofDays(3)));
    }

    @Test
    @DisplayName("B: a late or undated drawing still leaves staff a full day")
    void lateDrawingKeepsReviewDay() {
        Instant late = DUE.plus(Duration.ofHours(30));
        assertThat(CommissionDeadlinePolicy.reviewDueAt(DUE, late)).isEqualTo(late.plus(Duration.ofDays(1)));
        assertThat(CommissionDeadlinePolicy.reviewDueAt(null, late)).isEqualTo(late.plus(Duration.ofDays(1)));
    }
}

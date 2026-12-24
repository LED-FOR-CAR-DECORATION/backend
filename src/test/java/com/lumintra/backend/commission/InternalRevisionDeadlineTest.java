package com.lumintra.backend.commission;

import com.lumintra.backend.commission.domain.model.CommissionDeadlinePolicy;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** A draft staff send back: the designer's deadline is earlier than the one the customer sees. */
class InternalRevisionDeadlineTest {

    private static final Instant PROMISED = Instant.parse("2026-12-27T17:48:00Z");

    @Test
    @DisplayName("N: Sent back early, the fix is due one day before the customer's deadline")
    void fixDueAt_early_isOneDayBefore() {
        assertThat(CommissionDeadlinePolicy.fixDueAt(PROMISED, PROMISED.minus(Duration.ofHours(70))))
                .isEqualTo(PROMISED.minus(Duration.ofDays(1)));
    }

    @Test
    @DisplayName("B: Sent back during the review day, the time left is split between designer and staff")
    void fixDueAt_duringReviewDay_isHalfway() {
        assertThat(CommissionDeadlinePolicy.fixDueAt(PROMISED, PROMISED.minus(Duration.ofHours(12))))
                .isEqualTo(PROMISED.minus(Duration.ofHours(6)));
        assertThat(CommissionDeadlinePolicy.fixDueAt(PROMISED, PROMISED.minus(Duration.ofHours(25))))
                .isEqualTo(PROMISED.minus(Duration.ofMinutes(750)));
    }

    @Test
    @DisplayName("A: Sent back after the customer's deadline, no time is invented and the commission is overdue")
    void requestInternalRevision_afterDeadline_isOverdue() {
        CommissionRequestEntity commission = inReview(PROMISED);

        commission.requestInternalRevision(PROMISED.plusSeconds(60));

        assertThat(commission.getSlaDueAt()).isEqualTo(PROMISED);
        assertThat(commission.getCustomerDueAt()).isEqualTo(PROMISED);
        assertThat(commission.isSlaOverdue()).isTrue();
    }

    @Test
    @DisplayName("N: The customer's deadline survives several rounds of internal fixes")
    void internalRounds_keepCustomerDeadline() {
        CommissionRequestEntity commission = inReview(PROMISED);
        Instant rejectedAt = PROMISED.minus(Duration.ofHours(60));

        for (int round = 0; round < 3; round++) {
            commission.requestInternalRevision(rejectedAt.plus(Duration.ofHours(round * 10L)));
            assertThat(commission.getStatus()).isEqualTo(CommissionStatus.INTERNAL_REVISION_REQUIRED);
            assertThat(commission.getCustomerDueAt()).isEqualTo(PROMISED);
            assertThat(commission.getSlaDueAt()).isBefore(PROMISED);

            commission.submitInternalRevision();
            commission.setStatus(CommissionStatus.INTERNAL_REVIEW);
            assertThat(commission.getSlaDueAt()).isEqualTo(PROMISED);
            assertThat(commission.getCustomerDueAt()).isNull();
        }
    }

    @Test
    @DisplayName("B: Sending the same draft back twice does not shorten the customer's deadline")
    void requestInternalRevision_twice_keepsCustomerDeadline() {
        CommissionRequestEntity commission = inReview(PROMISED);

        commission.requestInternalRevision(PROMISED.minus(Duration.ofHours(60)));
        commission.requestInternalRevision(PROMISED.minus(Duration.ofHours(59)));

        assertThat(commission.getCustomerDueAt()).isEqualTo(PROMISED);
        assertThat(commission.getSlaDueAt()).isEqualTo(PROMISED.minus(Duration.ofDays(1)));
    }

    @Test
    @DisplayName("B: A new designer gets a full day; the customer's deadline moves only when it must")
    void restartInternalRevision_givesFullDay() {
        CommissionRequestEntity early = inReview(PROMISED);
        Instant now = PROMISED.minus(Duration.ofHours(60));
        early.requestInternalRevision(now);
        early.restartInternalRevision(now);
        assertThat(early.getSlaDueAt()).isEqualTo(now.plus(Duration.ofDays(1)));
        assertThat(early.getCustomerDueAt()).isEqualTo(PROMISED);

        CommissionRequestEntity late = inReview(PROMISED);
        Instant lateNow = PROMISED.minus(Duration.ofHours(2));
        late.requestInternalRevision(lateNow);
        late.restartInternalRevision(lateNow);
        assertThat(late.getSlaDueAt()).isEqualTo(lateNow.plus(Duration.ofDays(1)));
        assertThat(late.getCustomerDueAt()).isEqualTo(lateNow.plus(Duration.ofDays(2)));
    }

    @Test
    @DisplayName("B: A commission without any deadline keeps none")
    void requestInternalRevision_withoutDeadline_keepsNone() {
        CommissionRequestEntity commission = inReview(null);

        commission.requestInternalRevision(PROMISED);
        commission.submitInternalRevision();

        assertThat(commission.getSlaDueAt()).isNull();
        assertThat(commission.getCustomerDueAt()).isNull();
    }

    private static CommissionRequestEntity inReview(Instant dueAt) {
        CommissionRequestEntity commission = CommissionRequestEntity.createPendingReview(
                42L, "Mèo máy", "desc", "CUSTOM", "64x32", "{}", new BigDecimal("50000.00"), 1, 3L);
        commission.setStatus(CommissionStatus.INTERNAL_REVIEW);
        commission.setSlaDueAt(dueAt);
        return commission;
    }
}

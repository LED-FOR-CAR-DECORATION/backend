package com.lumintra.backend.store;

import com.lumintra.backend.store.api.request.CreateSubscriptionRequest;
import com.lumintra.backend.store.api.request.UpdateSubscriptionRequest;
import com.lumintra.backend.store.api.response.ManagedSubscriptionResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.SubscriptionDetailSnapshot;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionDurationSecondsTest {

    private static final long ONE_DAY_TWO_HOURS_THREE_MIN_FOUR_SEC = 86_400 + 2 * 3_600 + 3 * 60 + 4;

    private static CreateSubscriptionRequest create(boolean lifetime, Integer days, Long seconds) {
        return new CreateSubscriptionRequest("Plan", "PLAN", BigDecimal.TEN, null, null, null,
                lifetime, days, false, 0, 3, 3, List.of(), seconds);
    }

    @Test
    void createRequestPrefersSecondsAndDerivesThemFromDays() {
        assertThat(create(false, null, ONE_DAY_TWO_HOURS_THREE_MIN_FOUR_SEC).durationSeconds())
                .isEqualTo(ONE_DAY_TWO_HOURS_THREE_MIN_FOUR_SEC);
        assertThat(create(false, 30, null).durationSeconds()).isEqualTo(30 * 86_400L);
        assertThat(create(false, 30, 90L).durationSeconds()).isEqualTo(90L);
    }

    @Test
    void createRequestDurationRuleUsesSeconds() {
        assertThat(create(false, null, 60L).isDurationValid()).isTrue();
        assertThat(create(false, null, null).isDurationValid()).isFalse();
        assertThat(create(true, null, null).isDurationValid()).isTrue();
        assertThat(create(true, null, 60L).isDurationValid()).isFalse();
    }

    @Test
    void updateRequestDerivesSecondsFromDays() {
        var request = new UpdateSubscriptionRequest("Plan", BigDecimal.TEN, null, null, 7, false, null, null, null);
        assertThat(request.durationSeconds()).isEqualTo(7 * 86_400L);
    }

    @Test
    void entityKeepsDaysOnlyForWholeDays() {
        SubscriptionDetailEntity entity = SubscriptionDetailEntity.create(
                1L, "PLAN", "Plan", false, 30, false, 0, 3, 3, Map.of(), null);
        assertThat(entity.getDurationSeconds()).isEqualTo(30 * 86_400L);
        assertThat(entity.getDurationDays()).isEqualTo(30);

        entity.applyDurationSeconds(ONE_DAY_TWO_HOURS_THREE_MIN_FOUR_SEC);
        assertThat(entity.getDurationDays()).isNull();
        assertThat(entity.getEffectiveDurationSeconds()).isEqualTo(ONE_DAY_TWO_HOURS_THREE_MIN_FOUR_SEC);

        entity.applyDurationSeconds(null);
        assertThat(entity.getEffectiveDurationSeconds()).isNull();
    }

    @Test
    void legacyRowsFallBackToDays() {
        var snapshot = new SubscriptionDetailSnapshot(1L, "P", "P", false, 30, false, 0, 3, 3);
        assertThat(snapshot.effectiveDurationSeconds()).isEqualTo(30 * 86_400L);

        var managed = new ManagedSubscriptionResponse(1L, 2L, "P", "P", BigDecimal.TEN, false, 30, false,
                0, 3, 3, ProductStatus.PUBLISHED, Instant.EPOCH, null, null, null);
        assertThat(managed.durationSeconds()).isEqualTo(30 * 86_400L);
    }
}

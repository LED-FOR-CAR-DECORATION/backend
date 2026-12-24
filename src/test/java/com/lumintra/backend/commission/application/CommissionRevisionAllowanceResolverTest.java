package com.lumintra.backend.commission.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CommissionRevisionAllowanceResolverTest {

    private static int resolve(int maxRevisions, String breakdown, int subscriptionBonus) {
        CommissionRequestEntity commission = CommissionRequestEntity.builder()
                .commissionId(1L).maxRevisions(maxRevisions).priceBreakdownJson(breakdown).build();
        commission.grantLateRevision();
        return CommissionRevisionAllowanceResolver.resolveEffectiveMaxRevisions(
                commission, subscriptionBonus, new ObjectMapper());
    }

    @Test
    @DisplayName("N/B: the late bonus adds up with the subscription bonus, whenever the subscription was bought")
    void lateBonusIsKept() {
        String tierOfTwo = "{\"maxRevisions\":2}";
        assertThat(resolve(2, tierOfTwo, 0)).isEqualTo(3);
        assertThat(resolve(2, tierOfTwo, 2)).isEqualTo(5);
        // Subscription already counted in max_revisions when the commission was submitted.
        assertThat(resolve(4, tierOfTwo, 2)).isEqualTo(5);
        assertThat(resolve(2, null, 2)).isEqualTo(5);
    }
}

package com.lumintra.backend.commission;

import com.lumintra.backend.commission.api.response.DesignerOptionResponse;
import com.lumintra.backend.commission.application.RankDesignersUseCase;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.adapter.DesignerCompletedWorkLookupAdapter;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionCriterionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionCriterionRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.DesignCriterionLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Designer ranking with the workload query against a real schema. */
@DataJpaTest(
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = RankDesignersUseCaseTest.Config.class)
class RankDesignersUseCaseTest {

    private static DesignerCriterionSnapshot anime(int points) {
        return new DesignerCriterionSnapshot(1L, "Anime", points);
    }

    private static DesignerCriterionSnapshot logo(int points) {
        return new DesignerCriterionSnapshot(2L, "Logo", points);
    }

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = CommissionRequestEntity.class)
    @EnableJpaRepositories(basePackageClasses = CommissionRequestRepository.class)
    static class Config {}

    @Autowired CommissionRequestRepository commissions;
    @Autowired CommissionCriterionRepository commissionCriteria;

    private final EmployeeLookupService employees = mock(EmployeeLookupService.class);
    private final DesignCriterionLookupService criteria = mock(DesignCriterionLookupService.class);
    private RankDesignersUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new RankDesignersUseCase(employees, criteria, commissions);
        when(employees.findActiveDesigners(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                new EmployeeProfileSnapshot(5L, "An", "an@example.com"),
                new EmployeeProfileSnapshot(6L, "Binh", "binh@example.com"),
                new EmployeeProfileSnapshot(7L, "Chi", "chi@example.com"),
                new EmployeeProfileSnapshot(8L, "Dung", "dung@example.com"))));
        when(criteria.findByDesignerIds(any())).thenReturn(Map.of(
                6L, List.of(anime(3)), 7L, List.of(anime(1), logo(1)), 8L, List.of(anime(3))));
        assign(6L, CommissionStatus.IN_PROGRESS);
        assign(6L, CommissionStatus.PREVIEW_DELIVERED);
        assign(8L, CommissionStatus.INTERNAL_REVIEW);
        // Finished work does not count.
        assign(5L, CommissionStatus.COMPLETED);
        assign(5L, CommissionStatus.CANCELLED);
    }

    private CommissionRequestEntity assign(Long designerId, CommissionStatus status) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                7L, "Logo", "Animated logo", "CUSTOM", "32x64", "{}", new BigDecimal("100000.00"), 5, 3L);
        entity.setStatus(status);
        entity.setAssignedDesignerId(designerId);
        return commissions.saveAndFlush(entity);
    }

    @Test
    @DisplayName("N: most points in the requested criteria first, then the least busy; designers without a match come last")
    void ranksByMatchThenWorkload() {
        var ranked = useCase.execute(null, List.of(1L, 2L), Pageable.unpaged()).getContent();

        assertThat(ranked).extracting(DesignerOptionResponse::fullName).containsExactly("Dung", "Binh", "Chi", "An");
        assertThat(ranked).extracting(DesignerOptionResponse::matchedPoints).containsExactly(3, 3, 2, 0);
        assertThat(ranked).extracting(DesignerOptionResponse::matchedCriteria).containsExactly(1, 1, 2, 0);
        assertThat(ranked).extracting(DesignerOptionResponse::activeCommissions).containsExactly(1L, 2L, 0L, 0L);
    }

    @Test
    @DisplayName("N/B: only completed commissions add a skill point to the starting 10")
    void completedCommissionsAddPoints() {
        assertThat(useCase.execute(null, null, Pageable.unpaged()).getContent())
                .filteredOn(option -> option.designerId() == 5L || option.designerId() == 6L)
                .extracting(DesignerOptionResponse::totalPoints).containsExactly(11L, 10L);

        var completed = new DesignerCompletedWorkLookupAdapter(commissions);
        assertThat(completed.countCompletedCommissions(5L)).isEqualTo(1);
        assertThat(completed.countCompletedCommissions(6L)).isZero();
    }

    @Test
    @DisplayName("N/B: without criteria the least busy come first; pages cut the ranked list")
    void pagesTheRankedList() {
        assertThat(useCase.execute(null, null, Pageable.unpaged()).getContent())
                .extracting(DesignerOptionResponse::fullName).containsExactly("An", "Chi", "Dung", "Binh");

        var second = useCase.execute(null, null, PageRequest.of(1, 3));
        assertThat(second.getContent()).extracting(DesignerOptionResponse::fullName).containsExactly("Binh");
        assertThat(second.getTotalElements()).isEqualTo(4);
        assertThat(useCase.execute(null, null, PageRequest.of(9, 3)).getContent()).isEmpty();
    }

    @Test
    @DisplayName("N: criteria picked for a commission are stored with it")
    void storesCommissionCriteria() {
        Long id = assign(5L, CommissionStatus.IN_PROGRESS).getCommissionId();
        commissionCriteria.saveAllAndFlush(List.of(CommissionCriterionEntity.of(id, 1L), CommissionCriterionEntity.of(id, 2L)));

        assertThat(commissionCriteria.findByCommissionId(id)).extracting("criterionId").containsExactlyInAnyOrder(1L, 2L);
    }
}

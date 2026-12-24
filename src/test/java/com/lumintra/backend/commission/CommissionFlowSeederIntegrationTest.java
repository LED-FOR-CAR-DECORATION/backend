package com.lumintra.backend.commission;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.infrastructure.bootstrap.CommissionFlowDataSeeder;
import com.lumintra.backend.commission.infrastructure.bootstrap.CommissionPricingDataSeeder;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionAttachmentRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.payment.api.response.PaymentSessionResponse;
import com.lumintra.backend.payment.domain.model.CreatePaymentSessionCommand;
import com.lumintra.backend.payment.domain.service.PaymentSessionPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:commission_seeder_int_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.seed.test-customer-email=customer@lumintra.com",
        "app.seed.test-staff-email=staff@lumintra.com",
        "app.seed.test-designer-email=designer@lumintra.com"
})
@ActiveProfiles("test")
@Import({
        CommissionPricingDataSeeder.class,
        CommissionFlowDataSeeder.class,
        PricingInvariantValidator.class,
        CommissionFlowSeederIntegrationTest.TestConfig.class
})
class CommissionFlowSeederIntegrationTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired
    private CommissionPricingDataSeeder pricingDataSeeder;

    @Autowired
    private CommissionFlowDataSeeder flowDataSeeder;

    @Autowired
    private CommissionPriceConfigRepository configRepository;

    @Autowired
    private CommissionPricingTierRepository tierRepository;

    @Autowired
    private CommissionRequestRepository commissionRequestRepository;

    @Autowired
    private CommissionAttachmentRepository attachmentRepository;

    @Autowired
    private CommissionSubmissionRepository submissionRepository;

    @Autowired
    private CommissionMessageRepository messageRepository;

    @Autowired
    private CommissionDrawingDeadlineRepository drawingDeadlineRepository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @MockitoBean
    private CustomerLookupService customerLookupService;

    @MockitoBean
    private EmployeeLookupService employeeLookupService;

    @MockitoBean
    private PaymentSessionPort paymentSessionPort;

    @Test
    @DisplayName("Flow 3 Seeder IT: CommissionPricingDataSeeder + CommissionFlowDataSeeder persist full pricing & ticket graph idempotently")
    void seedersPersistRealJpaEntitiesIdempotently() {
        given(customerLookupService.findProfileByEmail("customer@lumintra.com"))
                .willReturn(Optional.of(new CustomerProfileSnapshot(42L, "Test Customer", "0901234567", "customer@lumintra.com")));
        given(employeeLookupService.findActiveStaffEmployeeIds()).willReturn(List.of(12L));
        given(employeeLookupService.findProfilesByEmployeeIds(List.of(12L)))
                .willReturn(Map.of(12L, new EmployeeProfileSnapshot(12L, "Test Staff", "staff@lumintra.com")));
        given(employeeLookupService.findActiveDesigners())
                .willReturn(List.of(new EmployeeProfileSnapshot(15L, "Test Designer", "designer@lumintra.com")));
        given(paymentSessionPort.createSession(any(CreatePaymentSessionCommand.class))).willAnswer(inv -> {
            CreatePaymentSessionCommand cmd = inv.getArgument(0);
            return PaymentSessionResponse.builder()
                    .paymentCode("LMTCMS" + cmd.targetId() + "SEED0001")
                    .targetType(cmd.targetType())
                    .targetId(cmd.targetId())
                    .amount(cmd.amount())
                    .expiresAt(Instant.now().plusSeconds(3600))
                    .build();
        });

        DefaultApplicationArguments args = new DefaultApplicationArguments();
        pricingDataSeeder.run(args);
        flowDataSeeder.run(args);
        entityManager.flush();
        entityManager.clear();
        assertBelievableTimelines();

        assertThat(configRepository.findActiveWithActiveOptions())
                .extracting(CommissionPriceConfigEntity::getRuleKey)
                .containsExactlyInAnyOrder(
                        "FORMAT_TYPE",
                        "MATRIX_SIZE",
                        "FRAME_RANGE",
                        CommissionFlowDataSeeder.RULE_ADDON_EXTRAS,
                        CommissionFlowDataSeeder.RULE_PALETTE_NOTES,
                        CommissionFlowDataSeeder.RULE_GIF_EXPORT_PROFILE
                );
        assertThat(tierRepository.findAllByIsActiveTrueOrderByDisplayOrderAsc())
                .hasSize(1)
                .first()
                .satisfies(tier -> {
                    assertThat(tier.getTierCode()).isEqualTo("CUSTOM");
                    assertThat(tier.getMaxRevisions()).isEqualTo(1);
                });

        java.time.LocalDate todayVn = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        int maxDecDay = todayVn.getMonthValue() == 12
                ? todayVn.getDayOfMonth()
                : java.time.YearMonth.of(todayVn.getYear(), 12).lengthOfMonth();

        List<CommissionRequestEntity> commissions = commissionRequestRepository.findAll();
        assertThat(commissions).hasSize(10 + maxDecDay);

        CommissionRequestEntity pendingPayment = commissions.stream()
                .filter(c -> c.getStatus() == CommissionStatus.PENDING_PAYMENT)
                .findFirst()
                .orElseThrow();
        assertThat(pendingPayment.getActivePaymentCode())
                .isEqualTo("LMTCMS" + pendingPayment.getCommissionId() + "SEED0001");

        CommissionRequestEntity previewDelivered = commissions.stream()
                .filter(c -> "Đồng Hồ Đo Tua Máy Xe".equals(c.getTitle()))
                .findFirst()
                .orElseThrow();
        List<CommissionSubmissionEntity> visiblePreviews = submissionRepository
                .findAllByCommissionIdAndStatusInOrderByVersionNumberAscSubmissionIdAsc(
                        previewDelivered.getCommissionId(),
                        CommissionSubmissionStatus.customerVisibleStatuses()
                );
        assertThat(visiblePreviews).hasSize(1);
        assertThat(visiblePreviews.get(0).getVersionNumber()).isEqualTo(2);
        assertThat(messageRepository.findAllByCommissionIdOrderByCreatedAtAsc(previewDelivered.getCommissionId()))
                .hasSize(3);

        CommissionRequestEntity completed = commissions.stream()
                .filter(c -> c.getStatus() == CommissionStatus.COMPLETED)
                .findFirst()
                .orElseThrow();
        assertThat(completed.getApprovedSubmissionId()).isNotNull();

        long attachmentCount = attachmentRepository.count();
        long submissionCount = submissionRepository.count();
        long messageCount = messageRepository.count();
        assertThat(attachmentCount).isEqualTo(7);
        assertThat(submissionCount).isGreaterThanOrEqualTo(5);
        assertThat(messageCount).isGreaterThanOrEqualTo(10);

        // Idempotent second run
        pricingDataSeeder.run(args);
        flowDataSeeder.run(args);

        assertThat(configRepository.count()).isEqualTo(6);
        assertThat(tierRepository.count()).isEqualTo(1);
        assertThat(commissionRequestRepository.count()).isEqualTo(10 + maxDecDay);
        assertThat(attachmentRepository.count()).isEqualTo(attachmentCount);
        assertThat(submissionRepository.count()).isEqualTo(submissionCount);
        assertThat(messageRepository.count()).isEqualTo(messageCount);
    }

    /** Nothing seeded may have happened in the future, out of order, or against the pricing and deadline rules. */
    private void assertBelievableTimelines() {
        Instant now = Instant.now();
        for (CommissionRequestEntity commission : commissionRequestRepository.findAll()) {
            String title = commission.getTitle();
            Long id = commission.getCommissionId();
            assertThat(commission.getCreatedAt()).as(title).isBefore(now);
            assertThat(commission.getUpdatedAt()).as(title).isBetween(commission.getCreatedAt(), now);

            Instant previous = commission.getCreatedAt();
            var messages = messageRepository.findAllByCommissionIdOrderByCreatedAtAsc(id);
            assertThat(messages).as(title).isSortedAccordingTo(
                    java.util.Comparator.comparing(message -> message.getMessageId()));
            assertThat(messages).as(title)
                    .allSatisfy(message -> assertThat(message.getCreatedAt()).isBetween(commission.getCreatedAt(), now));

            var submissions = submissionRepository.findAllByCommissionIdOrderByVersionNumberAscSubmissionIdAsc(id);
            for (CommissionSubmissionEntity submission : submissions) {
                assertThat(submission.getCreatedAt()).as(title).isBetween(previous, now);
                if (submission.getReviewedAt() != null) {
                    assertThat(submission.getReviewedAt()).as(title).isBetween(submission.getCreatedAt(), now);
                    previous = submission.getReviewedAt();
                }
            }

            if (commission.getStatus() == CommissionStatus.IN_PROGRESS) {
                assertThat(commission.getSlaDueAt()).as(title).isAfter(now);
                assertThat(drawingDeadlineRepository.findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(id))
                        .as(title).get().satisfies(open -> assertThat(open.getDueAt()).isEqualTo(commission.getSlaDueAt()));
            } else {
                assertThat(drawingDeadlineRepository.findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(id))
                        .as(title).isEmpty();
            }
            if (commission.getStatus() == CommissionStatus.INTERNAL_REVISION_REQUIRED) {
                assertThat(commission.getSlaDueAt()).as(title).isBetween(now, commission.getCustomerDueAt());
            }
            if (commission.getStatus() == CommissionStatus.PREVIEW_DELIVERED) {
                assertThat(commission.getAutoCompleteAt()).as(title).isAfter(now);
            }
            if (commission.getStatus() == CommissionStatus.COMPLETED) {
                assertThat(submissions).as(title).hasSize(commission.getRevisionsUsed() + 1);
                int paid = Math.max(0, commission.getRevisionsUsed() - commission.getMaxRevisions());
                assertThat(commission.getExtraRevisionFee()).as(title).isEqualByComparingTo(
                        commission.getInitialPrice().multiply(new java.math.BigDecimal("0.10"))
                                .multiply(java.math.BigDecimal.valueOf(paid)));
                assertThat(commission.getTotalPrice()).as(title).isEqualByComparingTo(
                        commission.getInitialPrice().add(commission.getExtraRevisionFee()));
            }
        }
    }
}

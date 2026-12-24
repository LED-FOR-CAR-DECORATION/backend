package com.lumintra.backend.commission;

import com.lumintra.backend.commission.application.service.CommissionCompletionService;
import com.lumintra.backend.commission.application.service.CommissionDrawingDeadlineService;
import com.lumintra.backend.commission.application.service.CommissionRevisionEstimateService;
import com.lumintra.backend.commission.application.service.CommissionSlaWorker;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.service.CommissionChatBroadcastPort;
import com.lumintra.backend.commission.domain.service.CommissionDeadlineMessages;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionDrawingDeadlineEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.media.domain.service.MediaViewUrlResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

/** Missed drawing deadlines with real transactions and row locks. */
@DataJpaTest(
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = CommissionDrawingDeadlineIntegrationTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CommissionDrawingDeadlineIntegrationTest {

    private static final Instant DUE = Instant.parse("2026-12-20T03:00:00Z");
    private static final Instant LATE = DUE.plusSeconds(1);

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = CommissionRequestEntity.class)
    @EnableJpaRepositories(basePackageClasses = CommissionRequestRepository.class)
    @Import({CommissionSlaWorker.class, CommissionDrawingDeadlineService.class, CommissionMessageMapper.class})
    static class Config {}

    @Autowired CommissionSlaWorker worker;
    @Autowired CommissionDrawingDeadlineService drawingDeadlines;
    @Autowired CommissionRequestRepository commissions;
    @Autowired CommissionDrawingDeadlineRepository deadlines;
    @Autowired CommissionMessageRepository messages;
    @Autowired PlatformTransactionManager transactions;
    @MockitoBean CommissionRevisionEstimateService estimates;
    @MockitoBean CommissionCompletionService completions;
    @MockitoBean CommissionChatBroadcastPort broadcast;
    @MockitoBean MediaViewUrlResolver mediaUrls;

    @AfterEach
    void cleanUp() {
        messages.deleteAll();
        deadlines.deleteAll();
        commissions.deleteAll();
    }

    /** A commission with 2 free revisions being drawn by designer 5. */
    private Long drawing(boolean withDeadline) {
        return new TransactionTemplate(transactions).execute(status -> {
            CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                    7L, "Logo", "Animated logo", "CUSTOM", "32x64", "{}", new BigDecimal("100000.00"), 2, 3L);
            entity.setStatus(CommissionStatus.IN_PROGRESS);
            entity.setAssignedDesignerId(5L);
            entity.setSlaDueAt(DUE);
            CommissionRequestEntity saved = commissions.save(entity);
            if (withDeadline) {
                drawingDeadlines.open(saved, DUE);
            }
            return saved.getCommissionId();
        });
    }

    /** What the use cases do: change the commission under its row lock. */
    private void locked(Long id, Consumer<CommissionRequestEntity> change) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            CommissionRequestEntity entity = commissions.findByIdForUpdate(id).orElseThrow();
            change.accept(entity);
            commissions.save(entity);
        });
    }

    private void submit(Long id, Instant at) {
        locked(id, entity -> {
            drawingDeadlines.submit(entity, at);
            entity.setStatus(CommissionStatus.INTERNAL_REVIEW);
        });
    }

    private void assertSettled(Long id, int times) {
        CommissionRequestEntity entity = commissions.findById(id).orElseThrow();
        assertThat(entity.getLateBonusRevisions()).isEqualTo(times);
        assertThat(entity.getMaxRevisions()).isEqualTo(2 + times);
        assertThat(deadlines.findAll()).filteredOn(deadline -> deadline.getLateAt() != null).hasSize(times);
        assertThat(messages.findAll()).filteredOn(message ->
                CommissionDeadlineMessages.LATE_DRAWING_COMPENSATION.equals(message.getContent())).hasSize(times);
    }

    @Test
    @DisplayName("N/B: one second late gives one flag and one free revision, however often the job runs")
    void settlesOnceAcrossRuns() {
        Long id = drawing(true);
        assertThat(worker.findMissedDrawingDeadlines(DUE)).isEmpty();
        assertThat(worker.settleMissedDrawing(id, DUE)).isFalse();
        assertSettled(id, 0);

        assertThat(worker.findMissedDrawingDeadlines(LATE)).containsExactly(id);
        assertThat(worker.settleMissedDrawing(id, LATE)).isTrue();
        assertThat(worker.settleMissedDrawing(id, LATE.plusSeconds(60))).isFalse();
        assertThat(worker.findMissedDrawingDeadlines(LATE.plusSeconds(60))).isEmpty();
        submit(id, LATE.plusSeconds(120));
        assertSettled(id, 1);
    }

    @Test
    @DisplayName("N: parallel runs settle one missed deadline once")
    void settlesOnceInParallel() throws Exception {
        Long id = drawing(true);
        int runs = 4;
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(runs)) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < runs; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return worker.settleMissedDrawing(id, LATE);
                }));
            }
            start.countDown();
            int settled = 0;
            for (Future<Boolean> result : results) {
                settled += result.get(20, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertThat(settled).isEqualTo(1);
        }
        assertSettled(id, 1);
    }

    @Test
    @DisplayName("N: a drawing handed in on time is never flagged, and staff get the review day")
    void onTimeSubmission() {
        Long id = drawing(true);
        submit(id, DUE.minus(Duration.ofHours(5)));

        assertThat(worker.findMissedDrawingDeadlines(DUE.plus(Duration.ofDays(3)))).isEmpty();
        assertThat(worker.settleMissedDrawing(id, DUE.plus(Duration.ofDays(3)))).isFalse();
        assertSettled(id, 0);
        assertThat(commissions.findById(id).orElseThrow().getSlaDueAt()).isEqualTo(DUE.plus(Duration.ofDays(1)));
    }

    @Test
    @DisplayName("N: a late drawing handed in before the job ran is settled on submission; the fix after a rejection is not timed")
    void lateSubmissionBeforeTheJob() {
        Long id = drawing(true);
        Instant submitted = DUE.plus(Duration.ofHours(2));
        submit(id, submitted);
        assertSettled(id, 1);

        Instant reviewDue = commissions.findById(id).orElseThrow().getSlaDueAt();
        assertThat(reviewDue).isEqualTo(submitted.plus(Duration.ofDays(1)));
        locked(id, entity -> entity.requestInternalRevision(submitted.plus(Duration.ofHours(4))));
        CommissionRequestEntity fixing = commissions.findById(id).orElseThrow();
        assertThat(fixing.getSlaDueAt()).isEqualTo(submitted.plus(Duration.ofHours(14)));
        assertThat(fixing.getCustomerDueAt()).isEqualTo(reviewDue);
        submit(id, reviewDue.plus(Duration.ofDays(2)));
        assertThat(commissions.findById(id).orElseThrow().getSlaDueAt()).isEqualTo(reviewDue);
        assertSettled(id, 1);
    }

    @Test
    @DisplayName("N: a customer revision is a new round that can be late once more")
    void revisionRoundCountsAgain() {
        Long id = drawing(true);
        submit(id, LATE);
        Instant revisionDue = DUE.plus(Duration.ofDays(5));
        locked(id, entity -> {
            entity.setStatus(CommissionStatus.IN_PROGRESS);
            drawingDeadlines.open(entity, revisionDue);
        });

        assertThat(worker.settleMissedDrawing(id, revisionDue)).isFalse();
        assertThat(worker.settleMissedDrawing(id, revisionDue.plusSeconds(1))).isTrue();
        assertThat(worker.settleMissedDrawing(id, revisionDue.plusSeconds(2))).isFalse();
        assertSettled(id, 2);
    }

    @Test
    @DisplayName("B: a commission assigned before the new rule is not flagged but still gets a review day")
    void commissionWithoutDeadlineIsNotFlagged() {
        Long id = drawing(false);
        assertThat(worker.findMissedDrawingDeadlines(LATE)).isEmpty();
        submit(id, LATE);
        assertSettled(id, 0);
        assertThat(commissions.findById(id).orElseThrow().getSlaDueAt()).isEqualTo(LATE.plus(Duration.ofDays(1)));
    }

    @Test
    @DisplayName("A: a failure rolls back flag, revision and message together, and the next run settles it")
    void failureRollsBackEverything() {
        Long id = drawing(true);
        doThrow(new IllegalStateException("broker down")).when(broadcast).broadcastMessage(anyLong(), any());
        assertThatThrownBy(() -> worker.settleMissedDrawing(id, LATE)).isInstanceOf(IllegalStateException.class);
        assertSettled(id, 0);

        doNothing().when(broadcast).broadcastMessage(anyLong(), any());
        assertThat(worker.findMissedDrawingDeadlines(LATE)).containsExactly(id);
        assertThat(worker.settleMissedDrawing(id, LATE)).isTrue();
        assertSettled(id, 1);
    }

    @Test
    @DisplayName("A: a missing commission is skipped")
    void missingCommission() {
        assertThat(worker.settleMissedDrawing(999L, LATE)).isFalse();
    }
}

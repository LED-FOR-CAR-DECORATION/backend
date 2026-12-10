package com.lumintra.backend.commission;

import com.lumintra.backend.commission.domain.model.CommissionMessageSenderRole;
import com.lumintra.backend.commission.domain.model.CommissionMessageType;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** PERF-03 / PERF-04: inbox and incremental-history queries (must stay portable to H2). */
@DataJpaTest(
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        }
)
@ActiveProfiles("test")
@ContextConfiguration(classes = CommissionConversationRepositoryQueryTest.Config.class)
class CommissionConversationRepositoryQueryTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = CommissionRequestEntity.class)
    @EnableJpaRepositories(basePackageClasses = CommissionRequestRepository.class)
    static class Config {}

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private CommissionRequestRepository commissionRepository;

    @Autowired
    private CommissionMessageRepository messageRepository;

    private CommissionRequestEntity commission(Long customerId, CommissionStatus status, Long staffId) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                customerId, "Logo", "Animated logo", "CUSTOM", "32x64", "{}",
                new BigDecimal("100000.00"), 5, staffId);
        entity.setStatus(status);
        return commissionRepository.save(entity);
    }

    private CommissionMessageEntity message(Long commissionId, String content) {
        return messageRepository.save(CommissionMessageEntity.create(
                commissionId, 7L, CommissionMessageSenderRole.CUSTOMER, CommissionMessageType.TEXT, content, null, null));
    }

    @Test
    @DisplayName("PERF-03 UTCID01 [N]: findLastMessagesByCommissionIds returns only the newest message of each commission")
    void lastMessagePerCommission() {
        CommissionRequestEntity first = commission(7L, CommissionStatus.IN_PROGRESS, 3L);
        CommissionRequestEntity second = commission(7L, CommissionStatus.COMPLETED, 3L);
        CommissionRequestEntity empty = commission(7L, CommissionStatus.PAID, 3L);
        message(first.getCommissionId(), "a1");
        CommissionMessageEntity firstLast = message(first.getCommissionId(), "a2");
        CommissionMessageEntity secondLast = message(second.getCommissionId(), "b1");
        entityManager.flush();

        List<CommissionMessageEntity> lasts = messageRepository.findLastMessagesByCommissionIds(
                List.of(first.getCommissionId(), second.getCommissionId(), empty.getCommissionId()));

        assertThat(lasts).extracting(CommissionMessageEntity::getMessageId)
                .containsExactlyInAnyOrder(firstLast.getMessageId(), secondLast.getMessageId());
    }

    @Test
    @DisplayName("PERF-03 UTCID02 [N]: conversation pages only contain chat-readable statuses of the customer / assigned staff")
    void conversationsFilterByChatReadableStatus() {
        CommissionRequestEntity active = commission(7L, CommissionStatus.IN_PROGRESS, 3L);
        CommissionRequestEntity done = commission(7L, CommissionStatus.COMPLETED, 4L);
        commission(7L, CommissionStatus.PENDING_REVIEW, 3L);
        commission(8L, CommissionStatus.IN_PROGRESS, 3L);
        entityManager.flush();

        Page<CommissionRequestEntity> mine = commissionRepository.findAllByCustomerIdAndStatusIn(
                7L, CommissionStatus.chatReadableStatuses(), PageRequest.of(0, 10));
        Page<CommissionRequestEntity> assigned = commissionRepository.findAllByAssignedStaffIdAndStatusIn(
                4L, CommissionStatus.chatReadableStatuses(), PageRequest.of(0, 10));

        assertThat(mine.getContent()).extracting(CommissionRequestEntity::getCommissionId)
                .containsExactlyInAnyOrder(active.getCommissionId(), done.getCommissionId());
        assertThat(assigned.getContent()).extracting(CommissionRequestEntity::getCommissionId)
                .containsExactly(done.getCommissionId());
    }

    @Test
    @DisplayName("PERF-04 UTCID01 [N]: after/before return the right slice in the right order with the limit applied")
    void incrementalHistorySlices() {
        Long id = commission(7L, CommissionStatus.IN_PROGRESS, 3L).getCommissionId();
        CommissionMessageEntity m1 = message(id, "1");
        CommissionMessageEntity m2 = message(id, "2");
        CommissionMessageEntity m3 = message(id, "3");
        CommissionMessageEntity m4 = message(id, "4");
        entityManager.flush();

        assertThat(messageRepository.findByCommissionIdAndMessageIdGreaterThanOrderByMessageIdAsc(id, m2.getMessageId(), Limit.of(10)))
                .extracting(CommissionMessageEntity::getMessageId)
                .containsExactly(m3.getMessageId(), m4.getMessageId());
        assertThat(messageRepository.findByCommissionIdAndMessageIdLessThanOrderByMessageIdDesc(id, m4.getMessageId(), Limit.of(2)))
                .extracting(CommissionMessageEntity::getMessageId)
                .containsExactly(m3.getMessageId(), m2.getMessageId());
        assertThat(messageRepository.findByCommissionIdAndMessageIdGreaterThanOrderByMessageIdAsc(id, m4.getMessageId(), Limit.of(10)))
                .isEmpty();
        assertThat(m1.getMessageId()).isLessThan(m2.getMessageId());
    }

    @Test
    @DisplayName("Staff visibility: findVisibleToStaff returns unclaimed and own commissions only, with optional status")
    void visibleToStaffQueue() {
        CommissionRequestEntity unclaimed = commission(7L, CommissionStatus.PENDING_REVIEW, null);
        CommissionRequestEntity own = commission(7L, CommissionStatus.IN_PROGRESS, 4L);
        commission(7L, CommissionStatus.IN_PROGRESS, 3L);
        entityManager.flush();

        var all = commissionRepository.findVisibleToStaff(4L, null, org.springframework.data.domain.PageRequest.of(0, 10));
        org.assertj.core.api.Assertions.assertThat(all.getContent())
                .extracting(CommissionRequestEntity::getCommissionId)
                .containsExactlyInAnyOrder(unclaimed.getCommissionId(), own.getCommissionId());

        var inProgress = commissionRepository.findVisibleToStaff(
                4L, CommissionStatus.IN_PROGRESS, org.springframework.data.domain.PageRequest.of(0, 10));
        org.assertj.core.api.Assertions.assertThat(inProgress.getContent())
                .extracting(CommissionRequestEntity::getCommissionId)
                .containsExactly(own.getCommissionId());
    }

    @Test
    @DisplayName("Staff visibility: findVisibleToStaffByStatusIn leaves out conversations of other staff")
    void visibleToStaffConversations() {
        CommissionRequestEntity own = commission(7L, CommissionStatus.IN_PROGRESS, 4L);
        commission(7L, CommissionStatus.IN_PROGRESS, 3L);
        entityManager.flush();

        var page = commissionRepository.findVisibleToStaffByStatusIn(
                4L, CommissionStatus.chatReadableStatuses(), org.springframework.data.domain.PageRequest.of(0, 10));
        org.assertj.core.api.Assertions.assertThat(page.getContent())
                .extracting(CommissionRequestEntity::getCommissionId)
                .containsExactly(own.getCommissionId());
    }
}

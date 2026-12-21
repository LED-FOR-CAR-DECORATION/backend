package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.RevisionRequestFakes;
import com.lumintra.backend.commission.domain.model.CommissionMessageSenderRole;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionRequestMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionAttachmentRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.shared.exception.commission.CommissionOwnershipMismatchException;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A commission assigned to staff A must not be visible to staff B; managers/admins still see everything. */
@ExtendWith(MockitoExtension.class)
class StaffCommissionVisibilityTest {

    private static final long STAFF_A = 3L;
    private static final long STAFF_B = 4L;

    @Mock CommissionRequestRepository commissionRepository;
    @Mock CommissionAttachmentRepository attachmentRepository;
    @Mock CommissionSubmissionRepository submissionRepository;
    @Mock CommissionMessageRepository messageRepository;
    @Mock CustomerLookupService customerLookupService;
    @Mock EmployeeLookupService employeeLookupService;

    private static CommissionRequestEntity commission(Long assignedStaffId, CommissionStatus status) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                12L, "Logo", "Animated logo", "CUSTOM", "32x64", "{}", new BigDecimal("100000.00"), 2, assignedStaffId);
        entity.setCommissionId(105L);
        entity.setStatus(status);
        return entity;
    }

    @Test
    @DisplayName("Visible to staff: unclaimed or own, never another staff's")
    void entityRule() {
        assertThat(commission(null, CommissionStatus.PENDING_REVIEW).isVisibleToStaff(STAFF_B)).isTrue();
        assertThat(commission(STAFF_A, CommissionStatus.PENDING_REVIEW).isVisibleToStaff(STAFF_A)).isTrue();
        assertThat(commission(STAFF_A, CommissionStatus.PENDING_REVIEW).isVisibleToStaff(STAFF_B)).isFalse();
    }

    @Test
    @DisplayName("Queue: plain staff gets the visible-to-staff query, managers the unrestricted one")
    void queueUsesStaffScopedQuery() {
        Page<CommissionRequestEntity> empty = new PageImpl<>(List.of());
        when(commissionRepository.findVisibleToStaff(eq(STAFF_B), isNull(), any(Pageable.class))).thenReturn(empty);
        when(commissionRepository.findAll(any(Pageable.class))).thenReturn(empty);
        GetStaffCommissionQueueUseCase useCase = new GetStaffCommissionQueueUseCase(
                commissionRepository, new CommissionRequestMapper(), customerLookupService, employeeLookupService);

        useCase.execute(null, STAFF_B);
        verify(commissionRepository).findVisibleToStaff(eq(STAFF_B), isNull(), any(Pageable.class));
        verify(commissionRepository, never()).findAll(any(Pageable.class));

        useCase.execute(null, null);
        verify(commissionRepository).findAll(any(Pageable.class));
    }

    private GetManagementCommissionDetailUseCase detailUseCase() {
        return new GetManagementCommissionDetailUseCase(
                commissionRepository, attachmentRepository, submissionRepository, new RevisionRequestFakes().repository,
                new CommissionRequestMapper(), customerLookupService, employeeLookupService,
                org.mockito.Mockito.mock(com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionCriterionRepository.class),
                org.mockito.Mockito.mock(com.lumintra.backend.iam.domain.service.DesignCriterionLookupService.class));
    }

    @Test
    @DisplayName("Detail: staff B is denied a commission assigned to staff A")
    void detailDeniesOtherStaff() {
        when(commissionRepository.findById(105L)).thenReturn(Optional.of(commission(STAFF_A, CommissionStatus.IN_PROGRESS)));

        assertThatThrownBy(() -> detailUseCase().execute(105L, STAFF_B, true, true))
                .isInstanceOf(AccessDeniedException.class);
        verify(attachmentRepository, never()).findAllByCommissionIdOrderByDisplayOrderAscAttachmentIdAsc(any());
    }

    @Test
    @DisplayName("Detail: assigned staff, unclaimed commission and managers are allowed")
    void detailAllowsOwnUnclaimedAndManager() {
        GetManagementCommissionDetailUseCase useCase = detailUseCase();

        when(commissionRepository.findById(105L)).thenReturn(Optional.of(commission(STAFF_A, CommissionStatus.IN_PROGRESS)));
        assertThatCode(() -> useCase.execute(105L, STAFF_A, true, true)).doesNotThrowAnyException();
        assertThatCode(() -> useCase.execute(105L, 1L, true, false)).doesNotThrowAnyException();

        when(commissionRepository.findById(105L)).thenReturn(Optional.of(commission(null, CommissionStatus.PENDING_REVIEW)));
        assertThatCode(() -> useCase.execute(105L, STAFF_B, true, true)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Chat history: staff B cannot read the chat of a commission assigned to staff A")
    void messagesDenyOtherStaff() {
        when(commissionRepository.findById(105L)).thenReturn(Optional.of(commission(STAFF_A, CommissionStatus.IN_PROGRESS)));
        ListCommissionMessagesUseCase useCase =
                new ListCommissionMessagesUseCase(commissionRepository, messageRepository, new CommissionMessageMapper());

        assertThatThrownBy(() -> useCase.execute(105L, STAFF_B, CommissionMessageSenderRole.STAFF, null, null, null, true))
                .isInstanceOf(CommissionOwnershipMismatchException.class);
        verify(messageRepository, never()).findAllByCommissionIdOrderByCreatedAtAsc(any());

        assertThatCode(() -> useCase.execute(105L, STAFF_A, CommissionMessageSenderRole.STAFF, null, null, null, true))
                .doesNotThrowAnyException();
        assertThatCode(() -> useCase.execute(105L, 1L, CommissionMessageSenderRole.STAFF, null, null, null, false))
                .doesNotThrowAnyException();
    }
}

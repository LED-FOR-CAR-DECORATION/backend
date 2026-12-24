package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.request.ReviewCommissionSubmissionRequest;
import com.lumintra.backend.commission.api.request.ReviewCommissionSubmissionRequest.ReviewAction;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewCommissionSubmissionUseCaseTest {

    @Mock
    private CommissionRequestRepository commissionRequestRepository;
    @Mock
    private CommissionSubmissionRepository commissionSubmissionRepository;
    @Mock
    private CommissionMessageRepository commissionMessageRepository;
    @Mock
    private EmployeeLookupService employeeLookupService;
    @InjectMocks
    private ReviewCommissionSubmissionUseCase useCase;

    @Test
    @DisplayName("N: Requesting a revision gives the designer an earlier deadline than the customer's")
    void execute_requestRevision_separatesDeadlines() {
        Instant promised = Instant.now().plus(Duration.ofDays(3));
        CommissionRequestEntity commission = CommissionRequestEntity.createPendingReview(
                42L, "Mèo máy", "desc", "CUSTOM", "64x32", "{}", new BigDecimal("50000.00"), 1, 3L);
        commission.setStatus(CommissionStatus.INTERNAL_REVIEW);
        commission.setSlaDueAt(promised);
        CommissionSubmissionEntity draft = CommissionSubmissionEntity.createDraft(36L, 5L, 1, "v1.webp", null);
        when(commissionRequestRepository.findById(36L)).thenReturn(Optional.of(commission));
        when(commissionSubmissionRepository.findById(9L)).thenReturn(Optional.of(draft));
        when(employeeLookupService.findProfileByEmployeeId(3L)).thenReturn(Optional.empty());
        when(employeeLookupService.findProfileByEmployeeId(5L)).thenReturn(Optional.empty());

        useCase.execute(36L, 9L, new ReviewCommissionSubmissionRequest(ReviewAction.REQUEST_REVISION, "Sáng hơn"), 3L, false);

        assertThat(draft.getStatus()).isEqualTo(CommissionSubmissionStatus.STAFF_REJECTED);
        assertThat(commission.getStatus()).isEqualTo(CommissionStatus.INTERNAL_REVISION_REQUIRED);
        assertThat(commission.getCustomerDueAt()).isEqualTo(promised);
        assertThat(commission.getSlaDueAt()).isEqualTo(promised.minus(Duration.ofDays(1)));
        verify(commissionRequestRepository).save(commission);
    }
}

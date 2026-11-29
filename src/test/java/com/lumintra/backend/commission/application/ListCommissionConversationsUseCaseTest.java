package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.request.CommissionConversationFilterRequest;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.StaffConversationList;
import com.lumintra.backend.commission.api.response.CommissionMessageResponse;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionRequestMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListCommissionConversationsUseCaseTest {

    @Mock private CommissionRequestRepository commissionRepository;
    @Mock private CommissionMessageRepository messageRepository;
    @Mock private CommissionRequestMapper commissionMapper;
    @Mock private CommissionMessageMapper messageMapper;
    @Mock private CustomerLookupService customerLookupService;
    @Mock private EmployeeLookupService employeeLookupService;

    @InjectMocks private ListCommissionConversationsUseCase useCase;

    private CommissionRequestEntity commission(long id) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                7L, "Logo", "Animated logo", "CUSTOM", "32x64", "{}", new BigDecimal("100000.00"), 5, 3L);
        entity.setCommissionId(id);
        return entity;
    }

    @Test
    @DisplayName("PERF-03 UTCID03 [N]: assigned=true lists only the caller's conversations and attaches the last message")
    void staffAssignedOnly() {
        CommissionRequestEntity entity = commission(501L);
        Page<CommissionRequestEntity> page = new PageImpl<>(List.of(entity), PageRequest.of(0, 50), 1);
        when(commissionRepository.findAllByAssignedStaffIdAndStatusIn(eq(3L), any(), any())).thenReturn(page);
        CommissionMessageEntity lastEntity = CommissionMessageEntity.createSystemMessage(501L, "hello");
        when(messageRepository.findLastMessagesByCommissionIds(List.of(501L))).thenReturn(List.of(lastEntity));
        CommissionMessageResponse last = CommissionMessageResponse.builder().messageId(9L).commissionId(501L).build();
        when(messageMapper.toResponse(lastEntity)).thenReturn(last);
        when(customerLookupService.findProfilesByCustomerIds(any())).thenReturn(java.util.Map.of());
        when(employeeLookupService.findProfilesByEmployeeIds(any())).thenReturn(java.util.Map.of());

        StaffConversationList result = useCase.listForStaff(3L, new CommissionConversationFilterRequest(true, 0, 50));

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().lastMessage()).isSameAs(last);
        verify(commissionRepository, never()).findAllByStatusIn(any(), any());
        verify(commissionMapper).toStaffQueueItem(eq(entity), anyMap(), anyMap());
    }

    @Test
    @DisplayName("PERF-03 UTCID04 [N]: empty page skips the last-message and profile lookups")
    void emptyPageSkipsLookups() {
        when(commissionRepository.findAllByStatusIn(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 50), 0));

        StaffConversationList result = useCase.listForStaff(null, null);

        assertThat(result.items()).isEmpty();
        verify(messageRepository, never()).findLastMessagesByCommissionIds(any());
    }

    @Test
    @DisplayName("PERF-03 UTCID05 [A]: customer conversations require an authenticated customer id")
    void customerRequiresIdentity() {
        assertThatThrownBy(() -> useCase.listForCustomer(null, null))
                .isInstanceOf(InsufficientAuthenticationException.class);
    }

    @Test
    @DisplayName("PERF-04 UTCID03 [B]: limit defaults to 50 and is capped at 200")
    void limitNormalization() {
        assertThat(ListCommissionMessagesUseCase.normalizeLimit(null)).isEqualTo(50);
        assertThat(ListCommissionMessagesUseCase.normalizeLimit(0)).isEqualTo(50);
        assertThat(ListCommissionMessagesUseCase.normalizeLimit(20)).isEqualTo(20);
        assertThat(ListCommissionMessagesUseCase.normalizeLimit(5000)).isEqualTo(200);
    }
}

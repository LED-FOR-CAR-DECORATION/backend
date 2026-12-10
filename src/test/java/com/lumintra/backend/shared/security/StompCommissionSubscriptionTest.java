package com.lumintra.backend.shared.security;

import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StompCommissionSubscriptionTest {

    @Mock JwtTokenProvider tokenProvider;
    @Mock TokenBlacklistService blacklistService;
    @Mock CommissionRequestRepository commissionRequestRepository;
    @Mock InternalEmployeeAccessService internalEmployeeAccessService;
    @InjectMocks StompAuthChannelInterceptor interceptor;

    private Message<byte[]> subscribe(String subject, String role) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/commissions/105");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                subject, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private void commissionAssignedTo(Long staffId) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                12L, "Logo", "Animated logo", "CUSTOM", "32x64", "{}", new BigDecimal("100000.00"), 2, staffId);
        entity.setCommissionId(105L);
        entity.setStatus(CommissionStatus.IN_PROGRESS);
        when(commissionRequestRepository.findById(105L)).thenReturn(Optional.of(entity));
    }

    @Test
    @DisplayName("Staff B cannot subscribe to the chat of a commission assigned to staff A")
    void otherStaffIsBlocked() {
        commissionAssignedTo(3L);
        when(internalEmployeeAccessService.requireActiveEmployeeId(eq("4"), any())).thenReturn(4L);

        assertThatThrownBy(() -> interceptor.preSend(subscribe("4", "STAFF"), mock(MessageChannel.class)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Assigned staff and admins can subscribe")
    void assignedStaffAndAdminAllowed() {
        commissionAssignedTo(3L);
        when(internalEmployeeAccessService.requireActiveEmployeeId(eq("3"), any())).thenReturn(3L);
        when(internalEmployeeAccessService.requireActiveEmployeeId(eq("1"), any())).thenReturn(1L);

        assertThatCode(() -> interceptor.preSend(subscribe("3", "STAFF"), mock(MessageChannel.class)))
                .doesNotThrowAnyException();
        assertThatCode(() -> interceptor.preSend(subscribe("1", "ADMIN"), mock(MessageChannel.class)))
                .doesNotThrowAnyException();
    }
}

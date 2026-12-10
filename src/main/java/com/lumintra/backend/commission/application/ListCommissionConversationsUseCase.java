package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.request.CommissionConversationFilterRequest;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.CustomerConversationItem;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.CustomerConversationList;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.StaffConversationItem;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.StaffConversationList;
import com.lumintra.backend.commission.api.response.CommissionMessageResponse;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionRequestMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.shared.response.PaginationMeta;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * PERF-03: commission chat inbox. One page of chat-readable commissions plus the latest message of each, loaded with
 * a single grouped query (previously the inbox fetched the full history of every conversation to show a preview).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListCommissionConversationsUseCase {

    private final CommissionRequestRepository commissionRepository;
    private final CommissionMessageRepository messageRepository;
    private final CommissionRequestMapper commissionMapper;
    private final CommissionMessageMapper messageMapper;
    private final CustomerLookupService customerLookupService;
    private final EmployeeLookupService employeeLookupService;

    public CustomerConversationList listForCustomer(Long customerId, CommissionConversationFilterRequest request) {
        if (customerId == null || customerId <= 0) {
            throw new InsufficientAuthenticationException("Authenticated customer identity is required.");
        }
        CommissionConversationFilterRequest filter = request != null ? request : new CommissionConversationFilterRequest();
        Page<CommissionRequestEntity> page = commissionRepository.findAllByCustomerIdAndStatusIn(
                customerId, CommissionStatus.chatReadableStatuses(), filter.toPageable());

        Map<Long, CommissionMessageResponse> lastMessages = lastMessagesOf(page.getContent());
        List<CustomerConversationItem> items = page.getContent().stream()
                .map(entity -> new CustomerConversationItem(
                        commissionMapper.toCustomerSummaryItem(entity),
                        lastMessages.get(entity.getCommissionId())))
                .toList();
        return new CustomerConversationList(items, PaginationMeta.from(page));
    }

    /**
     * @param employeeId caller's employee id; used only when {@code assigned=true} (staff's own conversations)
     */
    public StaffConversationList listForStaff(Long employeeId, CommissionConversationFilterRequest request) {
        return listForStaff(employeeId, request, null);
    }

    /**
     * @param visibleToStaffId plain staff caller: conversations assigned to other staff are left out;
     *                         {@code null} for admins.
     */
    public StaffConversationList listForStaff(
            Long employeeId, CommissionConversationFilterRequest request, Long visibleToStaffId) {
        CommissionConversationFilterRequest filter = request != null ? request : new CommissionConversationFilterRequest();
        Set<CommissionStatus> statuses = CommissionStatus.chatReadableStatuses();
        Page<CommissionRequestEntity> page;
        if (filter.assignedOnly() && employeeId != null) {
            page = commissionRepository.findAllByAssignedStaffIdAndStatusIn(employeeId, statuses, filter.toPageable());
        } else if (visibleToStaffId != null) {
            page = commissionRepository.findVisibleToStaffByStatusIn(visibleToStaffId, statuses, filter.toPageable());
        } else {
            page = commissionRepository.findAllByStatusIn(statuses, filter.toPageable());
        }

        List<CommissionRequestEntity> commissions = page.getContent();
        Map<Long, CommissionMessageResponse> lastMessages = lastMessagesOf(commissions);
        Map<Long, CustomerProfileSnapshot> customers = customerProfilesOf(commissions);
        Map<Long, EmployeeProfileSnapshot> employees = employeeProfilesOf(commissions);

        List<StaffConversationItem> items = commissions.stream()
                .map(entity -> new StaffConversationItem(
                        commissionMapper.toStaffQueueItem(entity, customers, employees),
                        lastMessages.get(entity.getCommissionId())))
                .toList();
        return new StaffConversationList(items, PaginationMeta.from(page));
    }

    private Map<Long, CommissionMessageResponse> lastMessagesOf(List<CommissionRequestEntity> commissions) {
        if (commissions.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> ids = commissions.stream().map(CommissionRequestEntity::getCommissionId).toList();
        return messageRepository.findLastMessagesByCommissionIds(ids).stream()
                .collect(Collectors.toMap(
                        CommissionMessageEntity::getCommissionId,
                        messageMapper::toResponse,
                        (first, second) -> first.messageId() >= second.messageId() ? first : second));
    }

    private Map<Long, CustomerProfileSnapshot> customerProfilesOf(List<CommissionRequestEntity> commissions) {
        Set<Long> ids = collect(commissions, CommissionRequestEntity::getCustomerId);
        return ids.isEmpty() ? Collections.emptyMap() : customerLookupService.findProfilesByCustomerIds(ids);
    }

    private Map<Long, EmployeeProfileSnapshot> employeeProfilesOf(List<CommissionRequestEntity> commissions) {
        Set<Long> ids = collect(commissions, CommissionRequestEntity::getAssignedStaffId);
        ids.addAll(collect(commissions, CommissionRequestEntity::getAssignedDesignerId));
        return ids.isEmpty() ? Collections.emptyMap() : employeeLookupService.findProfilesByEmployeeIds(ids);
    }

    private static Set<Long> collect(List<CommissionRequestEntity> commissions, Function<CommissionRequestEntity, Long> getter) {
        Set<Long> ids = new HashSet<>();
        for (CommissionRequestEntity entity : commissions) {
            Long id = getter.apply(entity);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }
}

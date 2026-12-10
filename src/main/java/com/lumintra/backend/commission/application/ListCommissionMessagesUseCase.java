package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.response.CommissionMessageResponse;
import com.lumintra.backend.commission.domain.model.CommissionMessageSenderRole;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.shared.exception.commission.CommissionNotFoundException;
import com.lumintra.backend.shared.exception.commission.CommissionOwnershipMismatchException;
import com.lumintra.backend.shared.exception.commission. InvalidCommissionStatusTransitionException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * UseCase implementing CMS-11: Listing chronological messages in a commission chat room.
 */
@Service
@RequiredArgsConstructor
public class ListCommissionMessagesUseCase {

    private static final Logger log = LoggerFactory.getLogger(ListCommissionMessagesUseCase.class);

    private final CommissionRequestRepository commissionRequestRepository;
    private final CommissionMessageRepository commissionMessageRepository;
    private final CommissionMessageMapper commissionMessageMapper;

    /** PERF-04: default and maximum page size when {@code after}/{@code before} is used. */
    public static final int DEFAULT_PAGE_LIMIT = 50;
    public static final int MAX_PAGE_LIMIT = 200;

    /** Full chronological history (original CMS-11 contract). */
    @Transactional(readOnly = true)
    public List<CommissionMessageResponse> execute(
            Long commissionId,
            Long callerId,
            CommissionMessageSenderRole callerRole) {
        return execute(commissionId, callerId, callerRole, null, null, null);
    }

    /**
     * PERF-04: incremental history. {@code afterMessageId} returns messages newer than that id (catch-up after a
     * reconnect), {@code beforeMessageId} returns the page older than that id (scroll back). Both are returned oldest
     * first. Without either, the full history is returned as before.
     */
    @Transactional(readOnly = true)
    public List<CommissionMessageResponse> execute(
            Long commissionId,
            Long callerId,
            CommissionMessageSenderRole callerRole,
            Long afterMessageId,
            Long beforeMessageId,
            Integer limit) {
        return execute(commissionId, callerId, callerRole, afterMessageId, beforeMessageId, limit, false);
    }

    /**
     * @param staffScoped true for a plain staff caller: the chat of a commission assigned to another staff member
     *                    is denied.
     */
    @Transactional(readOnly = true)
    public List<CommissionMessageResponse> execute(
            Long commissionId,
            Long callerId,
            CommissionMessageSenderRole callerRole,
            Long afterMessageId,
            Long beforeMessageId,
            Integer limit,
            boolean staffScoped) {

        requireReadableChat(commissionId, callerId, callerRole, staffScoped);

        if (afterMessageId == null && beforeMessageId == null) {
            return commissionMessageRepository.findAllByCommissionIdOrderByCreatedAtAsc(commissionId)
                    .stream()
                    .map(commissionMessageMapper::toResponse)
                    .toList();
        }

        Limit pageLimit = Limit.of(normalizeLimit(limit));
        if (afterMessageId != null) {
            return commissionMessageRepository
                    .findByCommissionIdAndMessageIdGreaterThanOrderByMessageIdAsc(commissionId, afterMessageId, pageLimit)
                    .stream()
                    .map(commissionMessageMapper::toResponse)
                    .toList();
        }

        List<CommissionMessageEntity> newestFirst = new ArrayList<>(commissionMessageRepository
                .findByCommissionIdAndMessageIdLessThanOrderByMessageIdDesc(commissionId, beforeMessageId, pageLimit));
        Collections.reverse(newestFirst);
        return newestFirst.stream().map(commissionMessageMapper::toResponse).toList();
    }

    static int normalizeLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return DEFAULT_PAGE_LIMIT;
        }
        return Math.min(limit, MAX_PAGE_LIMIT);
    }

    private void requireReadableChat(
            Long commissionId, Long callerId, CommissionMessageSenderRole callerRole, boolean staffScoped) {
        CommissionRequestEntity commission = commissionRequestRepository.findById(commissionId)
                .orElseThrow(() -> new CommissionNotFoundException("Commission request not found with id: " + commissionId));

        // AC01: Owning CUSTOMER or any STAFF/MANAGER/ADMIN
        if (callerRole == CommissionMessageSenderRole.CUSTOMER && !commission.isOwnedBy(callerId)) {
            log.warn("Commission chat history ownership mismatch [commissionId={}] [callerId={}] [ownerCustomerId={}]",
                    commissionId, callerId, commission.getCustomerId());
            throw new CommissionOwnershipMismatchException("You do not have permission to view this commission chat.");
        }

        if (staffScoped && callerRole == CommissionMessageSenderRole.STAFF && !commission.isVisibleToStaff(callerId)) {
            log.warn("Commission chat history denied: assigned to another staff [commissionId={}] [callerId={}] [assignedStaffId={}]",
                    commissionId, callerId, commission.getAssignedStaffId());
            throw new CommissionOwnershipMismatchException("This commission is assigned to another staff member.");
        }

        // AC02: Return chronological messages once status is at least PAID (active chat states + COMPLETED)
        CommissionStatus status = commission.getStatus();
        if (status == null || !status.isChatReadable()) {
            throw new InvalidCommissionStatusTransitionException(
                    "Commission chat history is not available in status: " + status
            );
        }
    }
}
package com.lumintra.backend.commission.application.service;

import com.lumintra.backend.commission.domain.model.CommissionDeadlinePolicy;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.service.CommissionChatBroadcastPort;
import com.lumintra.backend.commission.domain.service.CommissionDeadlineMessages;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionDrawingDeadlineEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionMessageMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Keeps the drawing deadlines of a commission and settles missed ones: one flag for the designer and one free revision
 * for the customer. Callers must hold the commission row lock, which makes each settlement happen once, and save the
 * commission themselves. Commissions assigned before these deadlines existed have none and are never flagged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class CommissionDrawingDeadlineService {

    private final CommissionDrawingDeadlineRepository deadlines;
    private final CommissionMessageRepository messages;
    private final CommissionMessageMapper messageMapper;
    private final CommissionChatBroadcastPort broadcast;

    /** Starts a drawing round for the assigned designer. */
    public void open(CommissionRequestEntity commission, Instant dueAt) {
        commission.moveDeadline(dueAt);
        deadlines.save(CommissionDrawingDeadlineEntity.open(
                commission.getCommissionId(), commission.getAssignedDesignerId(), dueAt));
    }

    /**
     * The designer hands in a drawing: the commission's deadline becomes the review deadline. A fix after an internal
     * rejection belongs to the review day, so the review goes back to the deadline promised to the customer. Call
     * before the status changes.
     */
    public void submit(CommissionRequestEntity commission, Instant now) {
        if (commission.getStatus() == CommissionStatus.INTERNAL_REVISION_REQUIRED) {
            commission.submitInternalRevision();
            return;
        }
        if (commission.getStatus() != CommissionStatus.IN_PROGRESS) {
            return;
        }
        Instant drawingDueAt = commission.getSlaDueAt();
        settleIfMissed(commission, now);
        deadlines.findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(commission.getCommissionId())
                .ifPresent(deadline -> {
                    deadline.submit(now);
                    deadlines.save(deadline);
                });
        commission.moveDeadline(CommissionDeadlinePolicy.reviewDueAt(drawingDueAt, now));
    }

    /** Another designer takes over. The previous one still answers for a deadline already missed. */
    public void release(CommissionRequestEntity commission, Instant now) {
        settleIfMissed(commission, now);
        deadlines.findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(commission.getCommissionId())
                .ifPresent(deadline -> {
                    deadline.release(now);
                    // Written before the next deadline is inserted: only one may be open per commission.
                    deadlines.saveAndFlush(deadline);
                });
    }

    /** @return {@code true} when a missed deadline was settled now, {@code false} when there is none or it already was */
    public boolean settleIfMissed(CommissionRequestEntity commission, Instant now) {
        CommissionDrawingDeadlineEntity deadline = deadlines
                .findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(commission.getCommissionId())
                .orElse(null);
        if (deadline == null || !deadline.markLateIfMissed(now)) {
            return false;
        }
        deadlines.save(deadline);
        commission.grantLateRevision();
        CommissionMessageEntity message = messages.save(CommissionMessageEntity.createSystemMessage(
                commission.getCommissionId(), CommissionDeadlineMessages.LATE_DRAWING_COMPENSATION));
        broadcast.broadcastMessage(commission.getCommissionId(), messageMapper.toResponse(message));
        log.info("Missed drawing deadline settled [commissionId={}] [designerId={}] [dueAt={}] [maxRevisions={}]",
                commission.getCommissionId(), deadline.getDesignerId(), deadline.getDueAt(), commission.getMaxRevisions());
        return true;
    }
}

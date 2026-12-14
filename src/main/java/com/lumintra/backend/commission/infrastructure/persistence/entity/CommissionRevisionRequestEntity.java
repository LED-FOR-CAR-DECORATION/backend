package com.lumintra.backend.commission.infrastructure.persistence.entity;

import com.lumintra.backend.commission.domain.model.CommissionRevisionRequestStatus;
import com.lumintra.backend.commission.domain.model.RevisionEstimateSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Durable record of a customer revision brief. The {@code EXTRA_FEE_CARD} chat message is only
 * the conversational view of it; designers read the brief from this table.
 */
@Entity
@Table(
        name = "commission_revision_request",
        indexes = {
                @Index(name = "idx_commission_revision_request_commission_status", columnList = "commission_id, status"),
                @Index(name = "uk_commission_revision_request_message", columnList = "message_id", unique = true)
        }
)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CommissionRevisionRequestEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "revision_request_id")
    private Long revisionRequestId;

    @Column(name = "commission_id", nullable = false)
    private Long commissionId;

    /** Read-only; declares the fk_commission_revision_request_commission constraint. Write commissionId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_revision_request_commission"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private CommissionRequestEntity commission;

    /** The EXTRA_FEE_CARD chat message that presented this brief to the customer. */
    @Column(name = "message_id", nullable = false)
    private Long messageId;

    /** Read-only; declares the fk_commission_revision_request_message constraint. Write messageId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "message_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_revision_request_message"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private CommissionMessageEntity message;

    /** 1-based revision sequence for the commission (free and paid revisions share the counter). */
    @Column(name = "revision_number", nullable = false)
    private int revisionNumber;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "uses_free_quota", nullable = false)
    private boolean usesFreeQuota;

    @Column(name = "revision_fee", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal revisionFee = BigDecimal.ZERO.setScale(2);

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    @Builder.Default
    private CommissionRevisionRequestStatus status = CommissionRevisionRequestStatus.PENDING;

    @Column(name = "payment_code", length = 100)
    private String paymentCode;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    /** Hours the designer committed to (BR-FL3-14: 1..72); null until estimated. */
    @Column(name = "estimated_hours")
    private Integer estimatedHours;

    @Enumerated(EnumType.STRING)
    @Column(name = "estimate_source", length = 40)
    private RevisionEstimateSource estimateSource;

    @Column(name = "estimated_at")
    private Instant estimatedAt;

    /** Internal deadline for the designer to deliver the revised draft. */
    @Column(name = "designer_due_at")
    private Instant designerDueAt;

    /** Deadline shown to the customer: designer deadline plus the 24h buffer (BR-FL3-14). */
    @Column(name = "customer_due_at")
    private Instant customerDueAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    public static CommissionRevisionRequestEntity open(
            Long commissionId,
            Long messageId,
            int revisionNumber,
            String description,
            boolean usesFreeQuota,
            BigDecimal revisionFee) {
        return CommissionRevisionRequestEntity.builder()
                .commissionId(commissionId)
                .messageId(messageId)
                .revisionNumber(Math.max(1, revisionNumber))
                .description(description)
                .usesFreeQuota(usesFreeQuota)
                .revisionFee(revisionFee)
                .status(CommissionRevisionRequestStatus.PENDING)
                .build();
    }

    public boolean isPending() {
        return status == CommissionRevisionRequestStatus.PENDING;
    }

    /** CMS-20: customer confirms a revision covered by free quota. */
    public void confirmFree(int revisionNumber, Instant now) {
        this.revisionNumber = Math.max(1, revisionNumber);
        this.usesFreeQuota = true;
        this.revisionFee = BigDecimal.ZERO.setScale(2);
        this.paymentCode = null;
        this.status = CommissionRevisionRequestStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    /** CMS-20: customer confirms a paid revision; checkout is opened. */
    public void awaitPayment(int revisionNumber, BigDecimal fee, String paymentCode, Instant now) {
        this.revisionNumber = Math.max(1, revisionNumber);
        this.usesFreeQuota = false;
        this.revisionFee = fee;
        this.paymentCode = paymentCode;
        this.status = CommissionRevisionRequestStatus.AWAITING_PAYMENT;
        this.confirmedAt = now;
    }

    /** CMS-21: extra revision fee settled. */
    public void markPaid(Instant paidAt) {
        this.status = CommissionRevisionRequestStatus.CONFIRMED;
        this.paidAt = paidAt;
    }

    /** CMS-22 / payment expiry: checkout abandoned, brief can be confirmed again. */
    public void reopen() {
        this.status = CommissionRevisionRequestStatus.PENDING;
        this.paymentCode = null;
        this.confirmedAt = null;
    }

    /** CMS-24 / CMS-28: the estimate is set and the designer starts the revision. */
    public void startWork(
            int estimatedHours,
            RevisionEstimateSource source,
            Instant estimatedAt,
            Instant designerDueAt,
            Instant customerDueAt) {
        if (this.status != CommissionRevisionRequestStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Revision request " + this.revisionRequestId + " must be CONFIRMED to start work (was " + this.status + ")");
        }
        this.estimatedHours = estimatedHours;
        this.estimateSource = source;
        this.estimatedAt = estimatedAt;
        this.designerDueAt = designerDueAt;
        this.customerDueAt = customerDueAt;
        this.status = CommissionRevisionRequestStatus.IN_PROGRESS;
    }

    public void supersede() {
        this.status = CommissionRevisionRequestStatus.SUPERSEDED;
    }

    /**
     * Customer rejects a pending revision brief card (no quota consumed, no fee charged). The card's
     * metadata records REJECTED and the reason; the record is closed as SUPERSEDED because staff
     * must post a new brief. A new enum value is avoided: the existing status check constraint on
     * the database would refuse it.
     */
    public void reject() {
        this.status = CommissionRevisionRequestStatus.SUPERSEDED;
    }

    /** A preview answering this revision was delivered to the customer. */
    public void complete(Instant now) {
        this.status = CommissionRevisionRequestStatus.COMPLETED;
        this.completedAt = now;
    }
}

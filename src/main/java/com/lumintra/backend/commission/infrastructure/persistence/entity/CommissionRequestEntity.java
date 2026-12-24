package com.lumintra.backend.commission.infrastructure.persistence.entity;

import com.lumintra.backend.commission.domain.model.CommissionDeadlinePolicy;
import com.lumintra.backend.commission.domain.model.CommissionRevisionEstimatePolicy;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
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
import java.util.Objects;

@Entity
@Table(
        name = "commission",
        indexes = {
                @Index(name = "idx_commission_customer_created", columnList = "customer_id, created_at"),
                @Index(name = "idx_commission_status_created", columnList = "status, created_at"),
                @Index(name = "idx_commission_assigned_staff", columnList = "assigned_staff_id"),
                @Index(name = "idx_commission_assigned_designer", columnList = "assigned_designer_id")
        }
)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CommissionRequestEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "commission_id")
    private Long commissionId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "tier_code", nullable = false, length = 50)
    private String tierCode;

    @Column(name = "target_matrix_dimensions", length = 50)
    private String targetMatrixDimensions;

    @Column(name = "price_breakdown_json", columnDefinition = "TEXT")
    private String priceBreakdownJson;

    @Column(name = "initial_price", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal initialPrice = BigDecimal.ZERO;

    @Column(name = "extra_revision_fee", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal extraRevisionFee = BigDecimal.ZERO;

    @Column(name = "total_price", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalPrice = BigDecimal.ZERO;

    @Column(name = "revisions_used", nullable = false)
    @Builder.Default
    private int revisionsUsed = 0;

    @Column(name = "max_revisions", nullable = false)
    @Builder.Default
    private int maxRevisions = 1;

    /** Free revisions granted because a drawing was late; already included in {@code maxRevisions}. */
    @Column(name = "late_bonus_revisions", nullable = false)
    @Builder.Default
    private int lateBonusRevisions = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    @Builder.Default
    private CommissionStatus status = CommissionStatus.PENDING_REVIEW;

    @Column(name = "assigned_staff_id")
    private Long assignedStaffId;

    @Column(name = "assigned_designer_id")
    private Long assignedDesignerId;

    @Column(name = "active_payment_code", length = 100)
    private String activePaymentCode;

    @Column(name = "approved_submission_id")
    private Long approvedSubmissionId;

    /** Read-only; declares the fk_commission_approved_submission constraint. Write approvedSubmissionId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_submission_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_approved_submission"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private CommissionSubmissionEntity approvedSubmission;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "quote_expires_at")
    private Instant quoteExpiresAt;

    @Column(name = "sla_due_at")
    private Instant slaDueAt;

    /**
     * The deadline promised to the customer while the designer fixes a draft staff sent back; {@code slaDueAt} is then
     * the designer's own, earlier one. Null in every other phase.
     */
    @Column(name = "customer_due_at")
    private Instant customerDueAt;

    @Column(name = "auto_complete_at")
    private Instant autoCompleteAt;

    @Column(name = "is_sla_overdue", nullable = false)
    @Builder.Default
    private boolean isSlaOverdue = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    public static CommissionRequestEntity createPendingReview(
            Long customerId,
            String title,
            String description,
            String tierCode,
            String targetMatrixDimensions,
            String priceBreakdownJson,
            BigDecimal initialPrice,
            int maxRevisions,
            Long assignedStaffId) {
        BigDecimal resolvedInitialPrice = initialPrice != null ? initialPrice : BigDecimal.ZERO;
        return CommissionRequestEntity.builder()
                .customerId(customerId)
                .title(title != null ? title.trim() : "")
                .description(description)
                .tierCode(tierCode != null ? tierCode.trim() : "")
                .targetMatrixDimensions(targetMatrixDimensions)
                .priceBreakdownJson(priceBreakdownJson)
                .initialPrice(resolvedInitialPrice)
                .extraRevisionFee(BigDecimal.ZERO)
                .totalPrice(resolvedInitialPrice)
                .revisionsUsed(0)
                .maxRevisions(maxRevisions)
                .status(CommissionStatus.PENDING_REVIEW)
                .assignedStaffId(assignedStaffId)
                .isSlaOverdue(false)
                .build();
    }

    /**
     * A plain staff member may see an unclaimed commission (so they can pick it up) or one assigned to them,
     * but not one another staff member owns. Managers and admins are not restricted by this rule.
     */
    public boolean isVisibleToStaff(Long staffId) {
        return assignedStaffId == null || Objects.equals(assignedStaffId, staffId);
    }

    public boolean isOwnedBy(Long candidateCustomerId) {
        return candidateCustomerId != null && Objects.equals(this.customerId, candidateCustomerId);
    }

    /**
     * CMS-17 AC02: Records the staff-approved submission as delivered preview, starts the
     * auto-complete countdown and transitions the commission to PREVIEW_DELIVERED.
     */
    public void deliverPreview(Long submissionId, Instant autoCompleteAt) {
        this.approvedSubmissionId = submissionId;
        this.autoCompleteAt = autoCompleteAt;
        this.status = CommissionStatus.PREVIEW_DELIVERED;
    }

    /**
     * CMS-26 AC01: the initial quote's payment session expired unpaid; PENDING_PAYMENT to EXPIRED.
     * {@code quoteExpiresAt} is kept so the customer can still see when the quote ran out.
     */
    public void expireQuote() {
        if (this.status != CommissionStatus.PENDING_PAYMENT) {
            throw new IllegalStateException(
                    "Commission " + this.commissionId + " must be PENDING_PAYMENT to expire its quote (was " + this.status + ")");
        }
        this.activePaymentCode = null;
        this.status = CommissionStatus.EXPIRED;
    }

    /**
     * CMS-18 AC02: Finalizes the commission with the customer-accepted submission,
     * stops the auto-complete countdown and transitions PREVIEW_DELIVERED to COMPLETED.
     */
    public void complete(Long acceptedSubmissionId) {
        if (this.status != CommissionStatus.PREVIEW_DELIVERED) {
            throw new IllegalStateException(
                    "Commission " + this.commissionId + " must be PREVIEW_DELIVERED to complete (was " + this.status + ")");
        }
        this.approvedSubmissionId = acceptedSubmissionId;
        this.autoCompleteAt = null;
        this.status = CommissionStatus.COMPLETED;
    }

    /**
     * CMS-20/21: an agreed revision goes straight to the designer, who must estimate it within
     * the estimate window (BR-FL3-13). {@code sla_due_at} becomes the estimate deadline.
     */
    public void awaitRevisionEstimate(Instant now) {
        this.status = CommissionStatus.AWAITING_ESTIMATE;
        this.slaDueAt = now.plus(CommissionRevisionEstimatePolicy.ESTIMATE_WINDOW);
        this.customerDueAt = null;
        this.isSlaOverdue = false;
        this.autoCompleteAt = null;
    }

    /**
     * CMS-24 / CMS-28: the revision estimate is set; {@code sla_due_at} becomes the designer's
     * delivery deadline and work starts (AWAITING_ESTIMATE to IN_PROGRESS).
     */
    public void startRevisionWork(Instant designerDueAt) {
        if (this.status != CommissionStatus.AWAITING_ESTIMATE) {
            throw new IllegalStateException(
                    "Commission " + this.commissionId + " must be AWAITING_ESTIMATE to start revision work (was " + this.status + ")");
        }
        this.slaDueAt = designerDueAt;
        this.isSlaOverdue = false;
        this.status = CommissionStatus.IN_PROGRESS;
    }

    /** A new phase starts with its own deadline, so the previous overdue mark no longer applies. */
    public void moveDeadline(Instant dueAt) {
        this.slaDueAt = dueAt;
        this.customerDueAt = null;
        this.isSlaOverdue = false;
    }

    /** Staff send a draft back: the designer gets an earlier deadline and the one promised to the customer stays. */
    public void requestInternalRevision(Instant now) {
        this.status = CommissionStatus.INTERNAL_REVISION_REQUIRED;
        if (this.slaDueAt == null) {
            return;
        }
        if (this.customerDueAt == null) {
            this.customerDueAt = this.slaDueAt;
        }
        this.slaDueAt = CommissionDeadlinePolicy.fixDueAt(this.customerDueAt, now);
        this.isSlaOverdue = !this.slaDueAt.isAfter(now);
    }

    /** The fix is handed in: staff review it against the deadline promised to the customer. */
    public void submitInternalRevision() {
        if (this.customerDueAt != null) {
            moveDeadline(this.customerDueAt);
        }
    }

    /** Another designer takes over the fix with a full day; the customer's deadline only moves if it has to. */
    public void restartInternalRevision(Instant now) {
        Instant promised = this.customerDueAt != null ? this.customerDueAt : this.slaDueAt;
        moveDeadline(now.plus(CommissionDeadlinePolicy.REVIEW_WINDOW));
        Instant earliest = this.slaDueAt.plus(CommissionDeadlinePolicy.REVIEW_WINDOW);
        this.customerDueAt = promised != null && promised.isAfter(earliest) ? promised : earliest;
    }

    /** One free revision for the customer because the designer missed a drawing deadline. */
    public void grantLateRevision() {
        this.maxRevisions++;
        this.lateBonusRevisions++;
    }

    public String resolveActivePaymentCode() {
        if (this.status != null && this.status.isPaymentPending()) {
            return this.activePaymentCode;
        }
        return null;
    }
}

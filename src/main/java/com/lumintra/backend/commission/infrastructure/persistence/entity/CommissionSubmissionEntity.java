package com.lumintra.backend.commission.infrastructure.persistence.entity;

import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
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

import java.time.Instant;

@Entity
@Table(
        name = "commission_submission",
        indexes = {
                @Index(name = "idx_commission_submission_commission_version", columnList = "commission_id, version_number"),
                @Index(name = "idx_commission_submission_commission_status", columnList = "commission_id, status")
        }
)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CommissionSubmissionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "submission_id")
    private Long submissionId;

    @Column(name = "commission_id", nullable = false)
    private Long commissionId;

    /** Read-only; declares the fk_commission_submission_commission constraint. Write commissionId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_submission_commission"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private CommissionRequestEntity commission;

    @Column(name = "designer_id", nullable = false)
    private Long designerId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "image_url", nullable = false, length = 1024)
    private String imageUrl;

    /** Copy of the artwork with the watermark; null for drafts submitted before watermarks existed. */
    @Column(name = "watermarked_image_url", length = 1024)
    private String watermarkedImageUrl;

    @Column(name = "designer_note", columnDefinition = "TEXT")
    private String designerNote;

    /** Revision brief this draft answers; null for drafts of the original request. */
    @Column(name = "revision_request_id")
    private Long revisionRequestId;

    /** Read-only; declares the fk_commission_submission_revision_request constraint. Write revisionRequestId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "revision_request_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_submission_revision_request"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private CommissionRevisionRequestEntity revisionRequest;

    /** Optional character version backing this submission (must belong to a COMMISSION character). */
    @Column(name = "character_version_id")
    private Long characterVersionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    @Builder.Default
    private CommissionSubmissionStatus status = CommissionSubmissionStatus.PENDING_STAFF_REVIEW;

    @Column(name = "reviewer_staff_id")
    private Long reviewerStaffId;

    @Column(name = "staff_review_note", columnDefinition = "TEXT")
    private String staffReviewNote;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static CommissionSubmissionEntity createDraft(
            Long commissionId,
            Long designerId,
            int versionNumber,
            String imageUrl,
            String designerNote) {
        return createDraft(commissionId, designerId, versionNumber, imageUrl, designerNote, null);
    }

    public static CommissionSubmissionEntity createDraft(
            Long commissionId,
            Long designerId,
            int versionNumber,
            String imageUrl,
            String designerNote,
            Long characterVersionId) {
        return CommissionSubmissionEntity.builder()
                .commissionId(commissionId)
                .designerId(designerId)
                .versionNumber(Math.max(1, versionNumber))
                .imageUrl(imageUrl != null ? imageUrl.trim() : "")
                .designerNote(designerNote != null && !designerNote.isBlank() ? designerNote.trim() : null)
                .characterVersionId(characterVersionId)
                .status(CommissionSubmissionStatus.PENDING_STAFF_REVIEW)
                .build();
    }

    /** The clean artwork reaches the customer only once they have accepted it. */
    public String resolveCustomerImageUrl() {
        return status == CommissionSubmissionStatus.CUSTOMER_ACCEPTED || watermarkedImageUrl == null
                ? imageUrl
                : watermarkedImageUrl;
    }

    public boolean isPendingStaffReview() {
        return this.status == CommissionSubmissionStatus.PENDING_STAFF_REVIEW;
    }

    /**
     * CMS-17 AC02: Staff approves this draft for customer delivery.
     */
    public void approveByStaff(Long staffId, Instant approvedAt) {
        this.status = CommissionSubmissionStatus.STAFF_APPROVED;
        this.reviewerStaffId = staffId;
        this.reviewedAt = approvedAt;
        this.deliveredAt = approvedAt;
    }

    public boolean isStaffApproved() {
        return this.status == CommissionSubmissionStatus.STAFF_APPROVED;
    }

    /**
     * CMS-18 AC02: Customer accepts the delivered preview backing the Deliverable Card.
     */
    public void acceptByCustomer() {
        if (!isStaffApproved()) {
            throw new IllegalStateException(
                    "Submission " + this.submissionId + " must be STAFF_APPROVED to be accepted (was " + this.status + ")");
        }
        this.status = CommissionSubmissionStatus.CUSTOMER_ACCEPTED;
    }

    public boolean isCustomerVisible() {
        return this.status != null && this.status.isCustomerVisible();
    }
}

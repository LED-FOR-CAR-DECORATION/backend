package com.lumintra.backend.commission.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One drawing deadline given to one designer: the first drawing, each customer revision, and each reassignment open a
 * new one. A set {@code late_at} is the designer's flag, so a deadline can never be flagged twice.
 * designer_id belongs to IAM, so it has no FK.
 */
@Entity
@Table(
        name = "commission_drawing_deadline",
        indexes = {
                @Index(name = "idx_commission_drawing_deadline_commission", columnList = "commission_id"),
                @Index(name = "idx_commission_drawing_deadline_designer", columnList = "designer_id"),
                @Index(name = "idx_commission_drawing_deadline_due", columnList = "due_at")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CommissionDrawingDeadlineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "drawing_deadline_id")
    private Long drawingDeadlineId;

    @Column(name = "commission_id", nullable = false)
    private Long commissionId;

    /** Read-only; declares the fk_commission_drawing_deadline_commission constraint. Write commissionId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_drawing_deadline_commission"))
    @Getter(AccessLevel.NONE)
    private CommissionRequestEntity commission;

    @Column(name = "designer_id", nullable = false)
    private Long designerId;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    /** When the missed deadline was recorded against the designer; null while on time. */
    @Column(name = "late_at")
    private Instant lateAt;

    /** When the work was given to another designer before a drawing was handed in. */
    @Column(name = "released_at")
    private Instant releasedAt;

    public static CommissionDrawingDeadlineEntity open(Long commissionId, Long designerId, Instant dueAt) {
        CommissionDrawingDeadlineEntity entity = new CommissionDrawingDeadlineEntity();
        entity.commissionId = commissionId;
        entity.designerId = designerId;
        entity.dueAt = dueAt;
        return entity;
    }

    /** @return {@code true} only the first time a missed deadline is recorded */
    public boolean markLateIfMissed(Instant now) {
        if (lateAt != null || submittedAt != null || releasedAt != null || !now.isAfter(dueAt)) {
            return false;
        }
        lateAt = now;
        return true;
    }

    public void submit(Instant now) {
        submittedAt = now;
    }

    public void release(Instant now) {
        releasedAt = now;
    }
}

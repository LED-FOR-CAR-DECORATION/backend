package com.lumintra.backend.commission.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A criterion staff picked when they assigned the commission. criterion_id belongs to IAM, so it has no FK. */
@Entity
@Table(
        name = "commission_criterion",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_commission_criterion_commission_criterion", columnNames = {"commission_id", "criterion_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CommissionCriterionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "commission_criterion_id")
    private Long commissionCriterionId;

    @Column(name = "commission_id", nullable = false)
    private Long commissionId;

    /** Read-only; declares the fk_commission_criterion_commission constraint. Write commissionId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_commission_criterion_commission"))
    @Getter(AccessLevel.NONE)
    private CommissionRequestEntity commission;

    @Column(name = "criterion_id", nullable = false)
    private Long criterionId;

    public static CommissionCriterionEntity of(Long commissionId, Long criterionId) {
        CommissionCriterionEntity entity = new CommissionCriterionEntity();
        entity.commissionId = commissionId;
        entity.criterionId = criterionId;
        return entity;
    }
}

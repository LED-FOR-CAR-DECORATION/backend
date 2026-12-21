package com.lumintra.backend.iam.infrastructure.persistence.entity;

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
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Skill points a designer put into a criterion; no row means none. */
@Entity
@Table(
        name = "designer_criterion",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_designer_criterion_employee_criterion", columnNames = {"employee_id", "criterion_id"}),
        indexes = @Index(name = "idx_designer_criterion_criterion", columnList = "criterion_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DesignerCriterionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "designer_criterion_id")
    private Long designerCriterionId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    /** Read-only; declares the fk_designer_criterion_employee constraint. Write employeeId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_designer_criterion_employee"))
    @Getter(AccessLevel.NONE)
    private EmployeeEntity employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "criterion_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_designer_criterion_criterion"))
    private DesignCriterionEntity criterion;

    @Column(name = "points", nullable = false)
    private int points;

    public static DesignerCriterionEntity link(Long employeeId, DesignCriterionEntity criterion, int points) {
        DesignerCriterionEntity link = new DesignerCriterionEntity();
        link.employeeId = employeeId;
        link.criterion = criterion;
        link.points = points;
        return link;
    }

    public void changePoints(int points) {
        this.points = points;
    }
}

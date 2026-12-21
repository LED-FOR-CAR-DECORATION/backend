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
import org.hibernate.annotations.CreationTimestamp;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;

/** A skill a designer declares about themselves; staff use it to pick who gets a commission. */
@Entity
@Table(
        name = "designer_skill",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_designer_skill_employee_name",
                columnNames = {"employee_id", "normalized_name"}),
        indexes = @Index(name = "idx_designer_skill_normalized_name", columnList = "normalized_name"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DesignerSkillEntity {

    public static final int MAX_NAME_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "skill_id")
    private Long skillId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    /** Read-only; declares the fk_designer_skill_employee constraint. Write employeeId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_designer_skill_employee"))
    @Getter(AccessLevel.NONE)
    private EmployeeEntity employee;

    /** As typed by the designer, for display. */
    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    /** Case- and spacing-insensitive form, so "Pixel Art" and "pixel  art" are the same skill. */
    @Column(name = "normalized_name", nullable = false, length = MAX_NAME_LENGTH)
    private String normalizedName;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static DesignerSkillEntity create(Long employeeId, String rawName) {
        DesignerSkillEntity skill = new DesignerSkillEntity();
        skill.employeeId = employeeId;
        skill.name = cleanName(rawName);
        skill.normalizedName = normalize(rawName);
        return skill;
    }

    public static String cleanName(String rawName) {
        return rawName == null ? "" : Normalizer.normalize(rawName, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
    }

    public static String normalize(String rawName) {
        return cleanName(rawName).toLowerCase(Locale.ROOT);
    }
}

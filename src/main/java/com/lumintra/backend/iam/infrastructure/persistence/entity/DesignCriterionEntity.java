package com.lumintra.backend.iam.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;

/** One entry of the shared list of criteria (art styles, techniques) used to match designers to commissions. */
@Entity
@Table(
        name = "design_criterion",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_design_criterion_normalized_name", columnNames = "normalized_name"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DesignCriterionEntity {

    public static final int MAX_NAME_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "criterion_id")
    private Long criterionId;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    /** Case- and spacing-insensitive form, so "Pixel Art" and "pixel  art" are the same criterion. */
    @Column(name = "normalized_name", nullable = false, length = MAX_NAME_LENGTH)
    private String normalizedName;

    /** A removed criterion is only hidden, so commissions that were matched with it keep its name. */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static DesignCriterionEntity create(String name) {
        DesignCriterionEntity criterion = new DesignCriterionEntity();
        criterion.active = true;
        criterion.rename(name);
        return criterion;
    }

    public void rename(String newName) {
        this.name = clean(newName);
        this.normalizedName = normalize(newName);
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public static String normalize(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private static String clean(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
    }
}

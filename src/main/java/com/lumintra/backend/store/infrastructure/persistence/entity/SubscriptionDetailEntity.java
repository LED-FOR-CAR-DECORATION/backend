package com.lumintra.backend.store.infrastructure.persistence.entity;

import com.lumintra.backend.store.domain.model.MemberTier;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "subscription_detail")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SubscriptionDetailEntity {

    public static final long SECONDS_PER_DAY = 86_400L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "subscription_detail_id")
    private Long subscriptionDetailId;

    @Column(name = "product_id", nullable = false, unique = true)
    private Long productId;

    /** Read-only; declares the fk_subscription_detail_product constraint. Write productId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_subscription_detail_product"))
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private ProductEntity product;

    @Column(name = "plan_code", nullable = false, unique = true, length = 100)
    private String planCode;

    @Column(name = "plan_name", nullable = false, length = 255)
    private String planName;

    @Column(name = "is_lifetime", nullable = false)
    private boolean isLifetime = true;

    /** Whole days, kept for older readers; null when the duration isn't a whole number of days. */
    @Column(name = "duration_days")
    private Integer durationDays;

    /** Plan validity in seconds (null for lifetime plans). Rows created before this column fall back to days. */
    @Column(name = "duration_seconds")
    private Long durationSeconds;

    /** Tier chosen by the manager; null means the storefront derives it from the plan's benefits. */
    @Enumerated(EnumType.STRING)
    @Column(name = "member_tier", length = 20)
    private MemberTier memberTier;

    @Column(name = "all_access_characters", nullable = false)
    private boolean allAccessCharacters = false;

    @Column(name = "max_commission_revisions", nullable = false)
    private int maxCommissionRevisions = 0;

    @Column(name = "max_mobile_profiles", nullable = false)
    private int maxMobileProfiles = 3;

    @Column(name = "max_diy_designs", nullable = false, columnDefinition = "integer default 3")
    private int maxDiyDesigns = 3;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "features", nullable = false)
    private Map<String, Object> features = new HashMap<>();

    @Column(name = "perks_description", columnDefinition = "TEXT")
    private String perksDescription;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    public static SubscriptionDetailEntity create(
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            Map<String, Object> features,
            String perksDescription) {
        return create(
                productId,
                planCode,
                planName,
                isLifetime,
                durationDays,
                allAccessCharacters,
                maxCommissionRevisions,
                maxMobileProfiles,
                3,
                features,
                perksDescription);
    }

    public static SubscriptionDetailEntity create(
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            Map<String, Object> features,
            String perksDescription) {
        SubscriptionDetailEntity entity = new SubscriptionDetailEntity();
        entity.setProductId(productId);
        entity.setPlanCode(planCode);
        entity.setPlanName(planName);
        entity.setLifetime(isLifetime);
        entity.applyDurationSeconds(isLifetime || durationDays == null ? null : durationDays * SECONDS_PER_DAY);
        entity.setAllAccessCharacters(false);
        entity.setMaxCommissionRevisions(Math.max(0, maxCommissionRevisions));
        entity.setMaxMobileProfiles(Math.max(0, maxMobileProfiles));
        entity.setMaxDiyDesigns(Math.max(0, maxDiyDesigns));
        entity.setFeatures(features != null ? new HashMap<>(features) : new HashMap<>());
        entity.setPerksDescription(perksDescription);
        return entity;
    }

    public static SubscriptionDetailEntity of(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            Map<String, Object> features,
            String perksDescription) {
        return of(
                subscriptionDetailId,
                productId,
                planCode,
                planName,
                isLifetime,
                durationDays,
                allAccessCharacters,
                maxCommissionRevisions,
                maxMobileProfiles,
                3,
                features,
                perksDescription);
    }

    public static SubscriptionDetailEntity of(
            Long subscriptionDetailId,
            Long productId,
            String planCode,
            String planName,
            boolean isLifetime,
            Integer durationDays,
            boolean allAccessCharacters,
            int maxCommissionRevisions,
            int maxMobileProfiles,
            int maxDiyDesigns,
            Map<String, Object> features,
            String perksDescription) {
        SubscriptionDetailEntity entity = create(
                productId,
                planCode,
                planName,
                isLifetime,
                durationDays,
                allAccessCharacters,
                maxCommissionRevisions,
                maxMobileProfiles,
                maxDiyDesigns,
                features,
                perksDescription
        );
        entity.setSubscriptionDetailId(subscriptionDetailId);
        return entity;
    }

    /** Sets the validity in seconds and keeps {@code durationDays} in step when it is a whole number of days. */
    public void applyDurationSeconds(Long seconds) {
        this.durationSeconds = seconds;
        this.durationDays = seconds != null && seconds % SECONDS_PER_DAY == 0
                ? Math.toIntExact(seconds / SECONDS_PER_DAY)
                : null;
    }

    /** Validity in seconds, falling back to {@code durationDays} for rows saved before {@code duration_seconds}. */
    public Long getEffectiveDurationSeconds() {
        if (durationSeconds != null) {
            return durationSeconds;
        }
        return durationDays != null ? durationDays * SECONDS_PER_DAY : null;
    }
}

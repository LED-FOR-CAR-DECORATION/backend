package com.lumintra.backend.store.infrastructure.persistence.entity;

import com.lumintra.backend.store.domain.model.MemberTier;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/** Manager-chosen display name and frame for one membership tier. Missing rows mean the defaults. */
@Entity
@Table(name = "membership_tier_setting")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MembershipTierSettingEntity {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "tier", length = 20)
    private MemberTier tier;

    @Column(name = "display_name", nullable = false, length = 40)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "frame_style", nullable = false, length = 20)
    private MemberTier frameStyle;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    public static MembershipTierSettingEntity of(MemberTier tier, String displayName, MemberTier frameStyle) {
        MembershipTierSettingEntity entity = new MembershipTierSettingEntity();
        entity.setTier(tier);
        entity.setDisplayName(displayName);
        entity.setFrameStyle(frameStyle);
        return entity;
    }
}

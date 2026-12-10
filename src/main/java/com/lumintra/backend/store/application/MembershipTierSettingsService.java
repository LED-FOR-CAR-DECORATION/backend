package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.domain.model.MemberTier;
import com.lumintra.backend.store.infrastructure.persistence.entity.MembershipTierSettingEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.MembershipTierSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads and saves the name and frame of each membership tier; tiers never saved use their defaults. */
@Service
@RequiredArgsConstructor
public class MembershipTierSettingsService {
    private final MembershipTierSettingRepository settings;

    @Transactional(readOnly = true)
    public List<MembershipTierSettingResponse> list() {
        Map<MemberTier, MembershipTierSettingEntity> saved = settings.findAll().stream()
                .collect(Collectors.toMap(MembershipTierSettingEntity::getTier, Function.identity()));
        return Arrays.stream(MemberTier.values())
                .map(tier -> {
                    MembershipTierSettingEntity row = saved.get(tier);
                    return row == null
                            ? new MembershipTierSettingResponse(tier, tier.defaultName(), tier)
                            : new MembershipTierSettingResponse(tier, row.getDisplayName(), row.getFrameStyle());
                })
                .toList();
    }

    @Transactional
    public List<MembershipTierSettingResponse> update(UpdateMembershipTierSettingsRequest request) {
        for (UpdateMembershipTierSettingsRequest.Item item : request.tiers()) {
            MembershipTierSettingEntity row = settings.findById(item.tier())
                    .orElseGet(() -> MembershipTierSettingEntity.of(item.tier(), item.displayName(), item.frameStyle()));
            row.setDisplayName(item.displayName());
            row.setFrameStyle(item.frameStyle());
            settings.save(row);
        }
        return list();
    }
}

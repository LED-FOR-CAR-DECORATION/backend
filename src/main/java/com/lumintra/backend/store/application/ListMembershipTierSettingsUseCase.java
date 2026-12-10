package com.lumintra.backend.store.application;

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

/** Lists all membership tiers with their display name and frame; tiers never saved use their defaults. */
@Service
@RequiredArgsConstructor
public class ListMembershipTierSettingsUseCase {
    private final MembershipTierSettingRepository settings;

    @Transactional(readOnly = true)
    public List<MembershipTierSettingResponse> execute() {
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
}

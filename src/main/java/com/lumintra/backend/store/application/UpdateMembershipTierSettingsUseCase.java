package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.infrastructure.persistence.entity.MembershipTierSettingEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.MembershipTierSettingRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Saves the display name and frame of the given membership tiers in one transaction. */
@Service
@RequiredArgsConstructor
public class UpdateMembershipTierSettingsUseCase {
    private static final Logger log = LoggerFactory.getLogger(UpdateMembershipTierSettingsUseCase.class);

    private final MembershipTierSettingRepository settings;
    private final ListMembershipTierSettingsUseCase listSettings;

    @Transactional
    public List<MembershipTierSettingResponse> execute(UpdateMembershipTierSettingsRequest request) {
        for (UpdateMembershipTierSettingsRequest.Item item : request.tiers()) {
            MembershipTierSettingEntity row = settings.findById(item.tier())
                    .orElseGet(() -> MembershipTierSettingEntity.of(item.tier(), item.displayName(), item.frameStyle()));
            row.setDisplayName(item.displayName());
            row.setFrameStyle(item.frameStyle());
            settings.save(row);
        }
        log.info("Membership tier settings updated [tiers={}]",
                request.tiers().stream().map(UpdateMembershipTierSettingsRequest.Item::tier).toList());
        return listSettings.execute();
    }
}

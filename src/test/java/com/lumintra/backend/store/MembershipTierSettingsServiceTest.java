package com.lumintra.backend.store;

import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.application.MembershipTierSettingsService;
import com.lumintra.backend.store.domain.model.MemberTier;
import com.lumintra.backend.store.infrastructure.persistence.entity.MembershipTierSettingEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.MembershipTierSettingRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MembershipTierSettingsServiceTest {

    @Mock
    MembershipTierSettingRepository settings;

    @InjectMocks
    MembershipTierSettingsService service;

    @Test
    void listFillsUnsavedTiersWithDefaults() {
        when(settings.findAll()).thenReturn(List.of(
                MembershipTierSettingEntity.of(MemberTier.GOLD, "KIM CƯƠNG", MemberTier.LEGEND)));

        assertThat(service.list()).containsExactly(
                new MembershipTierSettingResponse(MemberTier.BRONZE, "ĐỒNG", MemberTier.BRONZE),
                new MembershipTierSettingResponse(MemberTier.SILVER, "BẠC", MemberTier.SILVER),
                new MembershipTierSettingResponse(MemberTier.GOLD, "KIM CƯƠNG", MemberTier.LEGEND),
                new MembershipTierSettingResponse(MemberTier.LEGEND, "HUYỀN THOẠI", MemberTier.LEGEND));
    }

    @Test
    void updateCreatesOrChangesRows() {
        MembershipTierSettingEntity existing = MembershipTierSettingEntity.of(MemberTier.SILVER, "BẠC", MemberTier.SILVER);
        when(settings.findById(MemberTier.SILVER)).thenReturn(Optional.of(existing));
        when(settings.findById(MemberTier.BRONZE)).thenReturn(Optional.empty());
        when(settings.findAll()).thenReturn(List.of());

        service.update(new UpdateMembershipTierSettingsRequest(List.of(
                new UpdateMembershipTierSettingsRequest.Item(MemberTier.SILVER, "  TINH ANH ", MemberTier.GOLD),
                new UpdateMembershipTierSettingsRequest.Item(MemberTier.BRONZE, "TÂN BINH", MemberTier.SILVER))));

        assertThat(existing.getDisplayName()).isEqualTo("TINH ANH");
        assertThat(existing.getFrameStyle()).isEqualTo(MemberTier.GOLD);
        ArgumentCaptor<MembershipTierSettingEntity> saved = ArgumentCaptor.forClass(MembershipTierSettingEntity.class);
        verify(settings, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(1).getTier()).isEqualTo(MemberTier.BRONZE);
        assertThat(saved.getAllValues().get(1).getDisplayName()).isEqualTo("TÂN BINH");
    }
}

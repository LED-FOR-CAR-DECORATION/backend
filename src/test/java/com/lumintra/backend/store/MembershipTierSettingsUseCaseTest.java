package com.lumintra.backend.store;

import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.application.ListMembershipTierSettingsUseCase;
import com.lumintra.backend.store.application.UpdateMembershipTierSettingsUseCase;
import com.lumintra.backend.store.domain.model.MemberTier;
import com.lumintra.backend.store.infrastructure.persistence.entity.MembershipTierSettingEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.MembershipTierSettingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MembershipTierSettingsUseCaseTest {

    @Mock
    MembershipTierSettingRepository settings;

    ListMembershipTierSettingsUseCase list;
    UpdateMembershipTierSettingsUseCase update;

    @BeforeEach
    void setUp() {
        list = new ListMembershipTierSettingsUseCase(settings);
        update = new UpdateMembershipTierSettingsUseCase(settings, list);
    }

    @Test
    void listFillsUnsavedTiersWithDefaults() {
        when(settings.findAll()).thenReturn(List.of(
                MembershipTierSettingEntity.of(MemberTier.GOLD, "KIM CƯƠNG", MemberTier.LEGEND)));

        assertThat(list.execute()).containsExactly(
                new MembershipTierSettingResponse(MemberTier.BRONZE, "ĐỒNG", MemberTier.BRONZE),
                new MembershipTierSettingResponse(MemberTier.SILVER, "BẠC", MemberTier.SILVER),
                new MembershipTierSettingResponse(MemberTier.GOLD, "KIM CƯƠNG", MemberTier.LEGEND),
                new MembershipTierSettingResponse(MemberTier.LEGEND, "HUYỀN THOẠI", MemberTier.LEGEND));
    }

    @Test
    void updateChangesExistingRowsAndCreatesMissingOnes() {
        MembershipTierSettingEntity existing = MembershipTierSettingEntity.of(MemberTier.SILVER, "BẠC", MemberTier.SILVER);
        when(settings.findById(MemberTier.SILVER)).thenReturn(Optional.of(existing));
        when(settings.findById(MemberTier.BRONZE)).thenReturn(Optional.empty());
        when(settings.findAll()).thenReturn(List.of());

        update.execute(new UpdateMembershipTierSettingsRequest(List.of(
                new UpdateMembershipTierSettingsRequest.Item(MemberTier.SILVER, "  TINH ANH ", MemberTier.GOLD),
                new UpdateMembershipTierSettingsRequest.Item(MemberTier.BRONZE, "TÂN BINH", MemberTier.SILVER))));

        assertThat(existing.getDisplayName()).isEqualTo("TINH ANH");
        assertThat(existing.getFrameStyle()).isEqualTo(MemberTier.GOLD);
        ArgumentCaptor<MembershipTierSettingEntity> saved = ArgumentCaptor.forClass(MembershipTierSettingEntity.class);
        verify(settings, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(1).getTier()).isEqualTo(MemberTier.BRONZE);
        assertThat(saved.getAllValues().get(1).getDisplayName()).isEqualTo("TÂN BINH");
        assertThat(saved.getAllValues().get(1).getFrameStyle()).isEqualTo(MemberTier.SILVER);
    }

    @Test
    void updatePropagatesDatabaseFailure() {
        when(settings.findById(MemberTier.GOLD)).thenReturn(Optional.empty());
        when(settings.save(any())).thenThrow(new DataAccessResourceFailureException("database down"));

        assertThatThrownBy(() -> update.execute(new UpdateMembershipTierSettingsRequest(List.of(
                new UpdateMembershipTierSettingsRequest.Item(MemberTier.GOLD, "VÀNG", MemberTier.GOLD)))))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }
}

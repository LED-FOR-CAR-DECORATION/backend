package com.lumintra.backend.commission;

import com.lumintra.backend.commission.domain.model.ModifierType;
import com.lumintra.backend.commission.domain.model.SelectionType;
import com.lumintra.backend.commission.domain.model.UiType;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.infrastructure.bootstrap.CommissionPricingDataSeeder;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceOptionRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CommissionPricingDataSeederTest {

    @Mock
    private CommissionPriceConfigRepository configRepository;

    @Mock
    private CommissionPriceOptionRepository optionRepository;

    @Mock
    private CommissionPricingTierRepository tierRepository;

    @Mock
    private PricingInvariantValidator invariantValidator;

    @InjectMocks
    private CommissionPricingDataSeeder seeder;

    @Test
    @DisplayName("CMS-01 Seeder UTCID01 [N]: First run on empty database seeds system starter blueprint rules (with isBasePrice and BASE_PERCENT) and presets")
    void run_seedsSystemRulesAndTiers_whenDatabaseEmpty() {
        when(configRepository.count()).thenReturn(0L);

        when(configRepository.save(any(CommissionPriceConfigEntity.class))).thenAnswer(invocation -> {
            CommissionPriceConfigEntity entity = invocation.getArgument(0);
            if ("FORMAT_TYPE".equals(entity.getRuleKey())) {
                entity.setConfigId(1L);
                long optId = 1L;
                for (CommissionPriceOptionEntity opt : entity.getOptions()) {
                    opt.setOptionId(optId++);
                }
            } else if ("MATRIX_SIZE".equals(entity.getRuleKey())) {
                entity.setConfigId(2L);
                long optId = 10L;
                for (CommissionPriceOptionEntity opt : entity.getOptions()) {
                    opt.setOptionId(optId++);
                }
            } else if ("FRAME_RANGE".equals(entity.getRuleKey())) {
                entity.setConfigId(3L);
                long optId = 20L;
                for (CommissionPriceOptionEntity opt : entity.getOptions()) {
                    opt.setOptionId(optId++);
                }
            }
            return entity;
        });

        when(tierRepository.save(any(CommissionPricingTierEntity.class))).thenAnswer(invocation -> {
            CommissionPricingTierEntity entity = invocation.getArgument(0);
            if (entity.getTierId() == null) {
                entity.setTierId(100L);
            }
            return entity;
        });

        seeder.run(new DefaultApplicationArguments(new String[0]));

        ArgumentCaptor<CommissionPriceConfigEntity> configCaptor =
                ArgumentCaptor.forClass(CommissionPriceConfigEntity.class);
        verify(configRepository, times(3)).save(configCaptor.capture());

        List<CommissionPriceConfigEntity> savedConfigs = configCaptor.getAllValues();
        assertThat(savedConfigs).extracting(CommissionPriceConfigEntity::getRuleKey)
                .containsExactly("FORMAT_TYPE", "MATRIX_SIZE", "FRAME_RANGE");

        CommissionPriceConfigEntity formatType = savedConfigs.get(0);
        CommissionPriceOptionEntity gifOption = formatType.getOptions().stream()
                .filter(o -> "ANIMATED_GIF".equals(o.getOptionCode()))
                .findFirst()
                .orElseThrow();
        assertThat(gifOption.resolvedModifierType()).isEqualTo(ModifierType.BASE_PERCENT);
        assertThat(gifOption.getBasePrice()).isEqualByComparingTo("50.00");

        CommissionPriceConfigEntity matrixSize = savedConfigs.get(1);
        assertThat(matrixSize.isBasePrice()).isTrue();
        assertThat(matrixSize.getOptions())
                .extracting(CommissionPriceOptionEntity::getOptionCode, CommissionPriceOptionEntity::getOptionLabel)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("32x32", "32 x 32 điểm ảnh"),
                        org.assertj.core.groups.Tuple.tuple("64x32", "64 x 32 điểm ảnh"),
                        org.assertj.core.groups.Tuple.tuple("64x64", "64 x 64 điểm ảnh")
                );

        CommissionPriceConfigEntity frameRange = savedConfigs.get(2);
        assertThat(frameRange.getDependsOnOptionId()).isEqualTo(2L);
        assertThat(frameRange.isRequired()).isTrue();
        assertThat(frameRange.getSelectionType()).isEqualTo(SelectionType.QUANTITY);
        assertThat(frameRange.getUiType()).isEqualTo(UiType.NUMBER);
        assertThat(frameRange.getMinQuantity()).isEqualTo(2);
        assertThat(frameRange.getMaxQuantity()).isEqualTo(6);
        assertThat(frameRange.getOptions()).singleElement().satisfies(unit -> {
            assertThat(unit.getOptionCode()).isEqualTo("FRAME_UNIT");
            assertThat(unit.resolvedModifierType()).isEqualTo(ModifierType.FLAT_ADD);
            assertThat(unit.getBasePrice()).isEqualByComparingTo("5000.00");
        });

        ArgumentCaptor<CommissionPricingTierEntity> tierCaptor =
                ArgumentCaptor.forClass(CommissionPricingTierEntity.class);
        verify(tierRepository, times(1)).save(tierCaptor.capture());

        List<CommissionPricingTierEntity> savedTiers = tierCaptor.getAllValues();
        assertThat(savedTiers).extracting(CommissionPricingTierEntity::getTierCode)
                .containsExactly("CUSTOM");
        assertThat(savedTiers.get(0).getMaxRevisions()).isEqualTo(1);

        verify(invariantValidator, times(3)).validateRule(any());
        verify(invariantValidator, times(1)).validateTier(any(), any());
    }

    @Test
    @DisplayName("CMS-01 Seeder UTCID02 [N]: Subsequent run on already seeded database skips seeding idempotently")
    void run_skipsSeeding_whenDatabaseAlreadyPopulated() {
        when(configRepository.count()).thenReturn(3L);
        when(tierRepository.count()).thenReturn(3L);

        seeder.run(new DefaultApplicationArguments(new String[0]));

        verify(configRepository, never()).save(any());
        verify(tierRepository, never()).save(any());
        verifyNoInteractions(invariantValidator);
    }

    @Test
    @DisplayName("CMS-01 Seeder [N]: An already seeded range-based FRAME_RANGE is migrated once to a 2-6 frame count priced 5,000 per frame")
    void run_migratesLegacyFrameRangeToPerFrameQuantity() {
        when(configRepository.count()).thenReturn(3L);
        when(tierRepository.count()).thenReturn(1L);
        CommissionPriceConfigEntity legacy = CommissionPriceConfigEntity.builder()
                .configId(3L).ruleKey("FRAME_RANGE").name("Số lượng khung hình")
                .selectionType(SelectionType.SINGLE_SELECT).uiType(UiType.RADIO)
                .isSystem(true).isRequired(true).isActive(true).dependsOnOptionId(2L)
                .options(new ArrayList<>()).build();
        legacy.addOption(CommissionPriceOptionEntity.create("1-5", "1 - 5 Khung hình (Ngắn)",
                ModifierType.FLAT_ADD, BigDecimal.ZERO, true, 1));
        legacy.addOption(CommissionPriceOptionEntity.create("6-15", "6 - 15 Khung hình (Trung bình)",
                ModifierType.FLAT_ADD, new BigDecimal("30000.00"), false, 2));
        legacy.addOption(CommissionPriceOptionEntity.create("16-30", "16 - 30 Khung hình (Dài)",
                ModifierType.FLAT_ADD, new BigDecimal("60000.00"), false, 3));
        when(configRepository.findByRuleKey(anyString())).thenAnswer(inv ->
                "FRAME_RANGE".equals(inv.getArgument(0)) ? Optional.of(legacy) : Optional.empty());

        seeder.run(new DefaultApplicationArguments(new String[0]));

        verify(configRepository).save(legacy);
        verify(invariantValidator).validateRule(legacy);
        assertThat(legacy.getSelectionType()).isEqualTo(SelectionType.QUANTITY);
        assertThat(legacy.getUiType()).isEqualTo(UiType.NUMBER);
        assertThat(legacy.getMinQuantity()).isEqualTo(2);
        assertThat(legacy.getMaxQuantity()).isEqualTo(6);
        assertThat(legacy.getDependsOnOptionId()).isEqualTo(2L);
        assertThat(legacy.getOptions()).filteredOn(CommissionPriceOptionEntity::isActive).singleElement()
                .satisfies(unit -> {
                    assertThat(unit.getOptionCode()).isEqualTo("FRAME_UNIT");
                    assertThat(unit.getBasePrice()).isEqualByComparingTo("5000.00");
                });
        assertThat(legacy.getOptions()).hasSize(4);

        // Already a QUANTITY rule: the next start-up leaves it, and any manager edits, alone
        legacy.getOptions().get(3).setBasePrice(new BigDecimal("7000.00"));
        legacy.setMaxQuantity(8);
        seeder.run(new DefaultApplicationArguments(new String[0]));
        verify(configRepository, times(1)).save(any());
        assertThat(legacy.getMaxQuantity()).isEqualTo(8);
        assertThat(legacy.getOptions().get(3).getBasePrice()).isEqualByComparingTo("7000.00");
    }
}

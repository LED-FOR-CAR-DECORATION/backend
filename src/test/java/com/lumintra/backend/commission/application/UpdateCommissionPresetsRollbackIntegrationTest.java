package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.request.UpdateCommissionPresetsRequest;
import com.lumintra.backend.commission.domain.model.ModifierType;
import com.lumintra.backend.commission.domain.model.SelectionType;
import com.lumintra.backend.commission.domain.model.UiType;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionPricingMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceOptionRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import com.lumintra.backend.shared.exception.commission.InvalidRuleConfigurationException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:commission_presets_tx_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        UpdateCommissionPresetsUseCase.class,
        CommissionPricingMapper.class,
        PricingInvariantValidator.class
})
class UpdateCommissionPresetsRollbackIntegrationTest {

    @Autowired
    private UpdateCommissionPresetsUseCase updateCommissionPresetsUseCase;

    @Autowired
    private CommissionPricingTierRepository tierRepository;

    @Autowired
    private CommissionPriceConfigRepository configRepository;

    @Autowired
    private CommissionPriceOptionRepository optionRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private EntityManager entityManager;

    private CommissionPriceConfigEntity formatRule;
    private CommissionPriceOptionEntity staticOpt;

    @BeforeEach
    void setUp() {
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transactionTemplate.executeWithoutResult(status -> {
            tierRepository.deleteAll();
            optionRepository.deleteAll();
            configRepository.deleteAll();
            entityManager.flush();

            tierRepository.save(CommissionPricingTierEntity.builder()
                    .tierCode("CUSTOM")
                    .name("Tùy chỉnh")
                    .basePrice(new BigDecimal("100000"))
                    .discountPercent(BigDecimal.ZERO)
                    .maxRevisions(2)
                    .extraRevisionFeePercent(new BigDecimal("10.00"))
                    .isCustom(true)
                    .isActive(true)
                    .displayOrder(1)
                    .build());

            tierRepository.save(CommissionPricingTierEntity.builder()
                    .tierCode("BASIC")
                    .name("Gói Cơ Bản")
                    .basePrice(new BigDecimal("150000"))
                    .discountPercent(BigDecimal.ZERO)
                    .maxRevisions(1)
                    .extraRevisionFeePercent(new BigDecimal("10.00"))
                    .isCustom(false)
                    .isActive(true)
                    .displayOrder(2)
                    .build());

            formatRule = configRepository.save(CommissionPriceConfigEntity.builder()
                    .ruleKey("FORMAT_TYPE")
                    .name("Định dạng")
                    .selectionType(SelectionType.SINGLE_SELECT)
                    .uiType(UiType.RADIO)
                    .isRequired(true)
                    .isActive(true)
                    .displayOrder(1)
                    .build());

            staticOpt = optionRepository.save(CommissionPriceOptionEntity.builder()
                    .config(formatRule)
                    .optionCode("STATIC")
                    .optionLabel("Ảnh tĩnh")
                    .modifierType(ModifierType.FLAT_ADD)
                    .basePrice(BigDecimal.ZERO)
                    .isActive(true)
                    .displayOrder(1)
                    .build());
        });
    }

    @Test
    @DisplayName("Contributing §7: Multi-tier preset update rolls back completely when a later tier fails validation")
    void updatePresets_rollsBackAllTierAndRuleChangesWhenSecondPresetFails() {
        UpdateCommissionPresetsRequest failingRequest = new UpdateCommissionPresetsRequest(List.of(
                UpdateCommissionPresetsRequest.Preset.builder()
                        .tierCode("BASIC")
                        .tierName("Gói Cơ Bản Mới")
                        .basePrice(new BigDecimal("250000"))
                        .maxRevisions(4)
                        .extraRevisionFeePercent(new BigDecimal("10"))
                        .isActive(true)
                        .displayOrder(2)
                        .ruleConfigs(List.of(UpdateCommissionPresetsRequest.TierRuleConfig.builder()
                                .configId(formatRule.getConfigId())
                                .enabled(true)
                                .includedOptionIds(List.of(staticOpt.getOptionId()))
                                .allowCustomerInput(false)
                                .build()))
                        .build(),
                UpdateCommissionPresetsRequest.Preset.builder()
                        .tierCode("CUSTOM")
                        .tierName("Tùy chỉnh")
                        .basePrice(new BigDecimal("100000"))
                        .maxRevisions(2)
                        .extraRevisionFeePercent(new BigDecimal("10"))
                        .isActive(false)
                        .displayOrder(1)
                        .build()
        ));

        assertThatThrownBy(() -> updateCommissionPresetsUseCase.execute(failingRequest))
                .isInstanceOf(InvalidRuleConfigurationException.class)
                .hasMessageContaining("CUSTOM tier cannot be deactivated");

        transactionTemplate.executeWithoutResult(status -> {
            CommissionPricingTierEntity persistedBasic = tierRepository.findByTierCode("BASIC").orElseThrow();
            assertThat(persistedBasic.getName()).isEqualTo("Gói Cơ Bản");
            assertThat(persistedBasic.getBasePrice()).isEqualByComparingTo("150000");
            assertThat(persistedBasic.getMaxRevisions()).isEqualTo(1);
            assertThat(persistedBasic.getTierRules()).isEmpty();
            assertThat(persistedBasic.getIncludedOptions()).isEmpty();
        });
    }

    @Test
    @DisplayName("Contributing §7: Valid multi-tier preset update persists tierRules and revisions atomically")
    void updatePresets_persistsTierRulesAtomicallyWhenAllPresetsAreValid() {
        UpdateCommissionPresetsRequest validRequest = new UpdateCommissionPresetsRequest(List.of(
                UpdateCommissionPresetsRequest.Preset.builder()
                        .tierCode("BASIC")
                        .tierName("Gói Cơ Bản Mới")
                        .basePrice(new BigDecimal("250000"))
                        .maxRevisions(4)
                        .extraRevisionFeePercent(new BigDecimal("10"))
                        .isActive(true)
                        .displayOrder(2)
                        .ruleConfigs(List.of(UpdateCommissionPresetsRequest.TierRuleConfig.builder()
                                .configId(formatRule.getConfigId())
                                .enabled(true)
                                .includedOptionIds(List.of(staticOpt.getOptionId()))
                                .allowCustomerInput(false)
                                .build()))
                        .build()
        ));

        updateCommissionPresetsUseCase.execute(validRequest);

        transactionTemplate.executeWithoutResult(status -> {
            CommissionPricingTierEntity persistedBasic = tierRepository.findByTierCode("BASIC").orElseThrow();
            assertThat(persistedBasic.getName()).isEqualTo("Gói Cơ Bản Mới");
            assertThat(persistedBasic.getMaxRevisions()).isEqualTo(4);
            assertThat(persistedBasic.getTierRules()).hasSize(1);
            assertThat(persistedBasic.getTierRules().iterator().next().isEnabled()).isTrue();
            assertThat(persistedBasic.getIncludedOptions())
                    .extracting(CommissionPriceOptionEntity::getOptionId)
                    .containsExactly(staticOpt.getOptionId());
        });
    }
}

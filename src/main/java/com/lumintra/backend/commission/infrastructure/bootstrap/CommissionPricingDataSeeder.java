package com.lumintra.backend.commission.infrastructure.bootstrap;

import com.lumintra.backend.commission.domain.model.ModifierType;
import com.lumintra.backend.commission.domain.model.SelectionType;
import com.lumintra.backend.commission.domain.model.UiType;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceOptionRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;

@Component
@Order(5)
@RequiredArgsConstructor
public class CommissionPricingDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CommissionPricingDataSeeder.class);

    private static final BigDecimal STARTER_CUSTOM_BASE_PRICE = new BigDecimal("10000.00");
    private static final BigDecimal STARTER_MEDIUM_PRICE = new BigDecimal("10000.00");
    private static final BigDecimal STARTER_LARGE_PRICE = new BigDecimal("20000.00");
    private static final BigDecimal LEGACY_CUSTOM_BASE_PRICE = new BigDecimal("100000.00");
    private static final BigDecimal LEGACY_MEDIUM_PRICE = new BigDecimal("30000.00");
    private static final BigDecimal LEGACY_LARGE_PRICE = new BigDecimal("60000.00");

    private final CommissionPriceConfigRepository configRepository;
    private final CommissionPriceOptionRepository optionRepository;
    private final CommissionPricingTierRepository tierRepository;
    private final PricingInvariantValidator invariantValidator;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (configRepository.count() > 0 && tierRepository.count() > 0) {
            syncLegacyStarterPricesIfNeeded();
            log.info("Commission pricing data already seeded. Skipping starter blueprint creation.");
            return;
        }

        log.info("Seeding Commission pricing starter blueprint rules and presets...");

        // 1. System Rule: FORMAT_TYPE (ANIMATED_GIF scales via +50% of Base bucket)
        CommissionPriceConfigEntity formatTypeConfig = CommissionPriceConfigEntity.builder()
                .ruleKey("FORMAT_TYPE")
                .name("Định dạng hiển thị")
                .description("Chọn định dạng hình ảnh cho thiết kế LED (ảnh tĩnh hoặc ảnh động)")
                .selectionType(SelectionType.SINGLE_SELECT)
                .uiType(UiType.RADIO)
                .isBasePrice(false)
                .isRequired(true)
                .isSystem(true)
                .isActive(true)
                .displayOrder(1)
                .build();

        CommissionPriceOptionEntity staticImageOption = CommissionPriceOptionEntity.builder()
                .optionCode("STATIC_IMAGE")
                .optionLabel("Ảnh tĩnh")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(new BigDecimal("0.00"))
                .isDefault(true)
                .isActive(true)
                .displayOrder(1)
                .build();

        CommissionPriceOptionEntity animatedGifOption = CommissionPriceOptionEntity.builder()
                .optionCode("ANIMATED_GIF")
                .optionLabel("Ảnh động")
                .modifierType(ModifierType.BASE_PERCENT)
                .basePrice(new BigDecimal("50.00"))
                .isDefault(false)
                .isActive(true)
                .displayOrder(2)
                .build();

        formatTypeConfig.addOption(staticImageOption);
        formatTypeConfig.addOption(animatedGifOption);
        invariantValidator.validateRule(formatTypeConfig);
        formatTypeConfig = configRepository.save(formatTypeConfig);

        CommissionPriceOptionEntity savedAnimatedGif = formatTypeConfig.getOptions().stream()
                .filter(o -> "ANIMATED_GIF".equals(o.getOptionCode()))
                .findFirst()
                .orElseThrow();

        // 2. System Rule: MATRIX_SIZE (Marked isBasePrice = true so BASE_PERCENT scales with resolution)
        CommissionPriceConfigEntity matrixSizeConfig = CommissionPriceConfigEntity.builder()
                .ruleKey("MATRIX_SIZE")
                .name("Kích thước tấm LED")
                .description("Độ phân giải hiển thị tấm LED của thiết bị")
                .selectionType(SelectionType.SINGLE_SELECT)
                .uiType(UiType.RADIO)
                .isBasePrice(true)
                .isRequired(true)
                .isSystem(true)
                .isActive(true)
                .displayOrder(2)
                .build();

        CommissionPriceOptionEntity size32Option = CommissionPriceOptionEntity.builder()
                .optionCode("32x32")
                .optionLabel("32 x 32 điểm ảnh")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(new BigDecimal("0.00"))
                .isDefault(true)
                .isActive(true)
                .displayOrder(1)
                .build();

        CommissionPriceOptionEntity size32x64Option = CommissionPriceOptionEntity.builder()
                .optionCode("32x64")
                .optionLabel("32 x 64 điểm ảnh")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(STARTER_MEDIUM_PRICE)
                .isDefault(false)
                .isActive(true)
                .displayOrder(2)
                .build();

        CommissionPriceOptionEntity size64Option = CommissionPriceOptionEntity.builder()
                .optionCode("64x64")
                .optionLabel("64 x 64 điểm ảnh")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(STARTER_LARGE_PRICE)
                .isDefault(false)
                .isActive(true)
                .displayOrder(3)
                .build();

        matrixSizeConfig.addOption(size32Option);
        matrixSizeConfig.addOption(size32x64Option);
        matrixSizeConfig.addOption(size64Option);
        invariantValidator.validateRule(matrixSizeConfig);
        configRepository.save(matrixSizeConfig);

        // 3. System Rule: FRAME_RANGE (Conditional on ANIMATED_GIF)
        CommissionPriceConfigEntity frameRangeConfig = CommissionPriceConfigEntity.builder()
                .ruleKey("FRAME_RANGE")
                .name("Số lượng khung hình")
                .description("Số lượng khung hình chuyển động cho thiết kế ảnh động")
                .selectionType(SelectionType.SINGLE_SELECT)
                .uiType(UiType.RADIO)
                .isBasePrice(false)
                .isRequired(true)
                .isSystem(true)
                .isActive(true)
                .displayOrder(3)
                .dependsOnOptionId(savedAnimatedGif.getOptionId())
                .build();

        CommissionPriceOptionEntity frame1To5Option = CommissionPriceOptionEntity.builder()
                .optionCode("1-5")
                .optionLabel("1 - 5 Khung hình (Ngắn)")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(new BigDecimal("0.00"))
                .isDefault(true)
                .isActive(true)
                .displayOrder(1)
                .build();

        CommissionPriceOptionEntity frame6To15Option = CommissionPriceOptionEntity.builder()
                .optionCode("6-15")
                .optionLabel("6 - 15 Khung hình (Trung bình)")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(STARTER_MEDIUM_PRICE)
                .isDefault(false)
                .isActive(true)
                .displayOrder(2)
                .build();

        CommissionPriceOptionEntity frame16To30Option = CommissionPriceOptionEntity.builder()
                .optionCode("16-30")
                .optionLabel("16 - 30 Khung hình (Dài)")
                .modifierType(ModifierType.FLAT_ADD)
                .basePrice(STARTER_LARGE_PRICE)
                .isDefault(false)
                .isActive(true)
                .displayOrder(3)
                .build();

        frameRangeConfig.addOption(frame1To5Option);
        frameRangeConfig.addOption(frame6To15Option);
        frameRangeConfig.addOption(frame16To30Option);
        invariantValidator.validateRule(frameRangeConfig);
        configRepository.save(frameRangeConfig);

        // 4. Base Configurator Tier: CUSTOM (no presets seeded by default; preset support remains intact in schema/domain)
        CommissionPricingTierEntity customTier = CommissionPricingTierEntity.builder()
                .tierCode("CUSTOM")
                .name("Thiết kế tùy chỉnh")
                .description("Tự do cấu hình kích thước, hiệu ứng chuyển động và yêu cầu chi tiết theo ý muốn.")
                .basePrice(STARTER_CUSTOM_BASE_PRICE)
                .discountPercent(new BigDecimal("0.00"))
                .extraRevisionFeePercent(new BigDecimal("10.00"))
                .maxRevisions(1)
                .isCustom(true)
                .isActive(true)
                .displayOrder(1)
                .includedOptions(new HashSet<>())
                .triggerOptions(new HashSet<>())
                .build();

        invariantValidator.validateTier(customTier, null);
        tierRepository.save(customTier);

        log.info("Commission pricing starter blueprint rules and CUSTOM tier seeded successfully.");
    }

    private void syncLegacyStarterPricesIfNeeded() {
        tierRepository.findByTierCode("CUSTOM").ifPresent(customTier -> {
            if (customTier.getBasePrice() != null
                    && customTier.getBasePrice().compareTo(LEGACY_CUSTOM_BASE_PRICE) == 0) {
                customTier.setBasePrice(STARTER_CUSTOM_BASE_PRICE);
                tierRepository.save(customTier);
                log.info("Updated CUSTOM tier basePrice from 100000.00 to 10000.00.");
            }
        });

        updateRuleOptionPriceIfLegacy("MATRIX_SIZE", "32x64", LEGACY_MEDIUM_PRICE, STARTER_MEDIUM_PRICE);
        updateRuleOptionPriceIfLegacy("MATRIX_SIZE", "64x64", LEGACY_LARGE_PRICE, STARTER_LARGE_PRICE);
        updateRuleOptionPriceIfLegacy("FRAME_RANGE", "6-15", LEGACY_MEDIUM_PRICE, STARTER_MEDIUM_PRICE);
        updateRuleOptionPriceIfLegacy("FRAME_RANGE", "16-30", LEGACY_LARGE_PRICE, STARTER_LARGE_PRICE);
    }

    private void updateRuleOptionPriceIfLegacy(
            String ruleKey, String optionCode, BigDecimal legacyPrice, BigDecimal newPrice) {
        configRepository.findByRuleKey(ruleKey).ifPresent(config -> {
            if (config.getOptions() == null) {
                return;
            }
            boolean changed = false;
            for (CommissionPriceOptionEntity option : config.getOptions()) {
                if (optionCode.equalsIgnoreCase(option.getOptionCode())
                        && option.getBasePrice() != null
                        && option.getBasePrice().compareTo(legacyPrice) == 0) {
                    option.setBasePrice(newPrice);
                    changed = true;
                }
            }
            if (changed) {
                configRepository.save(config);
            }
        });
    }
}

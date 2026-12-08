package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.request.UpdateCommissionPresetsRequest;
import com.lumintra.backend.commission.api.response.ManagementPricingTierResponse;
import com.lumintra.backend.commission.domain.model.SelectionType;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierRuleEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionPricingMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceOptionRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import com.lumintra.backend.shared.exception.commission.InvalidRuleConfigurationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Creates or replaces commission presets and the mandatory CUSTOM base mode (CMS pricing, issue #107).
 *
 * <p>Each listed tier is replaced as a whole, keyed by its upper-cased {@code tierCode}; an unknown code creates
 * a new preset, tiers not listed stay unchanged. Presets are never hard-deleted: {@code isActive = false} hides
 * one. Commissions snapshot their price breakdown at submission, so changes only affect future requests, and
 * no CUSTOM-over-preset price floor is enforced.
 */
@Slf4j
@Service
public class UpdateCommissionPresetsUseCase {

    static final String CUSTOM_CODE = "CUSTOM";
    private static final BigDecimal DEFAULT_EXTRA_REVISION_FEE_PERCENT = new BigDecimal("10.00");

    private final CommissionPricingTierRepository tierRepository;
    private final CommissionPriceOptionRepository optionRepository;
    private final CommissionPriceConfigRepository configRepository;
    private final PricingInvariantValidator invariantValidator;
    private final CommissionPricingMapper pricingMapper;

    public UpdateCommissionPresetsUseCase(
            CommissionPricingTierRepository tierRepository,
            CommissionPriceOptionRepository optionRepository,
            PricingInvariantValidator invariantValidator,
            CommissionPricingMapper pricingMapper) {
        this(tierRepository, optionRepository, null, invariantValidator, pricingMapper);
    }

    @Autowired
    public UpdateCommissionPresetsUseCase(
            CommissionPricingTierRepository tierRepository,
            CommissionPriceOptionRepository optionRepository,
            CommissionPriceConfigRepository configRepository,
            PricingInvariantValidator invariantValidator,
            CommissionPricingMapper pricingMapper) {
        this.tierRepository = tierRepository;
        this.optionRepository = optionRepository;
        this.configRepository = configRepository;
        this.invariantValidator = invariantValidator;
        this.pricingMapper = pricingMapper;
    }

    @Transactional
    public List<ManagementPricingTierResponse> execute(UpdateCommissionPresetsRequest request) {
        List<UpdateCommissionPresetsRequest.Preset> items = request.presets();
        rejectDuplicateCodes(items);

        Map<String, CommissionPricingTierEntity> tiersByCode = tierRepository.findAll().stream()
                .collect(Collectors.toMap(t -> normalize(t.getTierCode()), Function.identity(), (a, b) -> a));
        Map<Long, CommissionPriceOptionEntity> optionsById = loadOptions(items);
        Map<Long, CommissionPriceConfigEntity> configsById = loadConfigs(items);

        CommissionPricingTierEntity customTier = tiersByCode.values().stream()
                .filter(CommissionPricingTierEntity::isCustom)
                .findFirst()
                .orElse(null);

        List<CommissionPricingTierEntity> changed = new ArrayList<>();
        for (UpdateCommissionPresetsRequest.Preset item : items) {
            String code = normalize(item.tierCode());
            CommissionPricingTierEntity tier = tiersByCode.get(code);
            boolean customCode = CUSTOM_CODE.equals(code);
            if (customCode && (tier != null ? !tier.isCustom() : customTier != null)) {
                throw new InvalidRuleConfigurationException("Tier code CUSTOM is reserved for the CUSTOM base mode.");
            }
            if (tier == null) {
                tier = newTier(code, customCode);
                tiersByCode.put(code, tier);
                if (customCode) {
                    customTier = tier;
                }
            }
            apply(tier, item, optionsById, configsById);
            changed.add(tier);
        }

        for (CommissionPricingTierEntity tier : changed) {
            invariantValidator.validateTier(tier, customTier);
        }
        tierRepository.saveAll(changed);
        log.info("Commission presets updated [tierCodes={}]",
                changed.stream().map(CommissionPricingTierEntity::getTierCode).toList());

        CommissionPricingTierEntity activeCustom = customTier != null && customTier.isActive() ? customTier : null;
        return tiersByCode.values().stream()
                .sorted(Comparator.comparingInt(CommissionPricingTierEntity::getDisplayOrder)
                        .thenComparing(CommissionPricingTierEntity::getTierCode))
                .map(tier -> pricingMapper.toManagementTierDetail(tier, activeCustom))
                .toList();
    }

    private void apply(CommissionPricingTierEntity tier, UpdateCommissionPresetsRequest.Preset item,
                       Map<Long, CommissionPriceOptionEntity> optionsById,
                       Map<Long, CommissionPriceConfigEntity> configsById) {
        boolean active = item.isActive() == null || item.isActive();
        BigDecimal discount = item.discountPercent() != null ? item.discountPercent() : BigDecimal.ZERO;
        Set<CommissionPriceOptionEntity> triggers = resolve(item.triggerOptionIds(), optionsById);

        if (tier.isCustom()) {
            Set<CommissionPriceOptionEntity> included = resolve(item.includedOptionIds(), optionsById);
            if (!active) {
                throw new InvalidRuleConfigurationException("CUSTOM tier cannot be deactivated.");
            }
            if (!included.isEmpty() || !triggers.isEmpty()) {
                throw new InvalidRuleConfigurationException(
                        "CUSTOM tier cannot bundle options or have trigger options.");
            }
            if (item.ruleConfigs() != null && !item.ruleConfigs().isEmpty()) {
                throw new InvalidRuleConfigurationException("CUSTOM tier cannot define per-tier rule overrides.");
            }
            if (discount.signum() != 0) {
                throw new InvalidRuleConfigurationException("CUSTOM tier cannot have a bundle discount.");
            }

            setCommonFields(tier, item, discount, active);
            tier.getIncludedOptions().clear();
            tier.getTriggerOptions().clear();
            tier.getTierRules().clear();
            return;
        }

        Set<CommissionPriceOptionEntity> included;
        if (item.ruleConfigs() != null) {
            included = applyPerTierRuleConfigs(tier, item.ruleConfigs(), optionsById, configsById, active);
        } else {
            included = resolve(item.includedOptionIds(), optionsById);
            validateBundledOptions(tier.getTierCode(), included, active);
        }

        validateTriggerOptions(tier.getTierCode(), triggers, active);
        setCommonFields(tier, item, discount, active);
        tier.getIncludedOptions().clear();
        tier.getIncludedOptions().addAll(included);
        tier.getTriggerOptions().clear();
        tier.getTriggerOptions().addAll(triggers);
    }

    private static void setCommonFields(
            CommissionPricingTierEntity tier,
            UpdateCommissionPresetsRequest.Preset item,
            BigDecimal discount,
            boolean active) {
        tier.setName(item.tierName().trim());
        tier.setDescription(item.description() != null ? item.description().trim() : null);
        tier.setBasePrice(item.basePrice());
        tier.setDiscountPercent(discount);
        tier.setMaxRevisions(item.maxRevisions());
        tier.setExtraRevisionFeePercent(item.extraRevisionFeePercent() != null
                ? item.extraRevisionFeePercent() : DEFAULT_EXTRA_REVISION_FEE_PERCENT);
        tier.setActive(active);
        tier.setDisplayOrder(item.displayOrder() != null ? item.displayOrder() : 0);
    }

    private Set<CommissionPriceOptionEntity> applyPerTierRuleConfigs(
            CommissionPricingTierEntity tier,
            List<UpdateCommissionPresetsRequest.TierRuleConfig> ruleConfigs,
            Map<Long, CommissionPriceOptionEntity> optionsById,
            Map<Long, CommissionPriceConfigEntity> configsById,
            boolean tierActive) {
        String tierCode = tier.getTierCode();
        Set<Long> seenConfigIds = new HashSet<>();
        Set<CommissionPriceOptionEntity> derivedIncluded = new LinkedHashSet<>();
        Map<Long, CommissionPricingTierRuleEntity> existingByConfigId = tier.getTierRules().stream()
                .filter(tr -> tr.getConfig() != null && tr.getConfig().getConfigId() != null)
                .collect(Collectors.toMap(tr -> tr.getConfig().getConfigId(), Function.identity(), (a, b) -> a));

        Set<Long> retainedConfigIds = new HashSet<>();

        for (UpdateCommissionPresetsRequest.TierRuleConfig rc : ruleConfigs) {
            if (!seenConfigIds.add(rc.configId())) {
                throw new InvalidRuleConfigurationException(String.format(
                        "Rule config ID %d is listed more than once for tier '%s'.", rc.configId(), tierCode));
            }
            CommissionPriceConfigEntity config = configsById.get(rc.configId());
            if (config == null) {
                throw new InvalidRuleConfigurationException(String.format(
                        "Pricing rule config with ID %d does not exist.", rc.configId()));
            }

            Set<CommissionPriceOptionEntity> ruleOptions = resolve(rc.includedOptionIds(), optionsById);
            boolean allowCustomer = Boolean.TRUE.equals(rc.allowCustomerInput());
            Integer fixedQty = null;
            String fixedText = null;

            if (rc.enabled()) {
                if (tierActive && !config.isActive()) {
                    throw new InvalidRuleConfigurationException(String.format(
                            "Preset '%s' enables inactive rule '%s'.", tierCode, config.getRuleKey()));
                }
                for (CommissionPriceOptionEntity option : ruleOptions) {
                    if (option.getConfig() == null || !Objects.equals(option.getConfig().getConfigId(), config.getConfigId())) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "Option ID %d does not belong to rule '%s'.", option.getOptionId(), config.getRuleKey()));
                    }
                    if (tierActive && !option.isActive()) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "Preset '%s' references inactive option ID %d.", tierCode, option.getOptionId()));
                    }
                }

                SelectionType type = config.getSelectionType();
                if (type == SelectionType.SINGLE_SELECT) {
                    if (ruleOptions.size() != 1) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "Preset '%s' must select exactly one option for enabled rule '%s'.",
                                tierCode, config.getRuleKey()));
                    }
                    allowCustomer = false;
                    derivedIncluded.addAll(ruleOptions);
                } else if (type == SelectionType.MULTI_SELECT) {
                    if (!allowCustomer && ruleOptions.isEmpty()) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "Preset '%s' must select at least one option or allow customer input for rule '%s'.",
                                tierCode, config.getRuleKey()));
                    }
                    derivedIncluded.addAll(ruleOptions);
                } else if (type == SelectionType.QUANTITY) {
                    if (!ruleOptions.isEmpty()) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "QUANTITY rule '%s' cannot bundle choice options.", config.getRuleKey()));
                    }
                    if (!allowCustomer) {
                        if (rc.fixedQuantity() == null) {
                            throw new InvalidRuleConfigurationException(String.format(
                                    "Preset '%s' requires a fixed quantity for rule '%s' when customer input is disabled.",
                                    tierCode, config.getRuleKey()));
                        }
                        int minQ = config.getMinQuantity() != null ? config.getMinQuantity() : 0;
                        int maxQ = config.getMaxQuantity() != null ? config.getMaxQuantity() : Integer.MAX_VALUE;
                        if (rc.fixedQuantity() < minQ || rc.fixedQuantity() > maxQ) {
                            throw new InvalidRuleConfigurationException(String.format(
                                    "Fixed quantity for rule '%s' must be between %d and %d.",
                                    config.getRuleKey(), minQ, maxQ));
                        }
                        fixedQty = rc.fixedQuantity();
                    }
                } else if (type == SelectionType.TEXT_INPUT) {
                    if (!ruleOptions.isEmpty()) {
                        throw new InvalidRuleConfigurationException(String.format(
                                "TEXT_INPUT rule '%s' cannot bundle choice options.", config.getRuleKey()));
                    }
                    if (!allowCustomer) {
                        fixedText = rc.fixedTextValue() != null ? rc.fixedTextValue().trim() : "";
                        if (config.isRequired() && fixedText.isEmpty()) {
                            throw new InvalidRuleConfigurationException(String.format(
                                    "Preset '%s' requires a fixed text value for required rule '%s'.",
                                    tierCode, config.getRuleKey()));
                        }
                        if (fixedText.isEmpty()) {
                            fixedText = null;
                        }
                    }
                }
            } else {
                allowCustomer = false;
            }

            CommissionPricingTierRuleEntity entity = existingByConfigId.get(config.getConfigId());
            if (entity == null) {
                entity = CommissionPricingTierRuleEntity.builder()
                        .tier(tier)
                        .config(config)
                        .build();
                tier.getTierRules().add(entity);
            }
            entity.setEnabled(rc.enabled());
            entity.setAllowCustomerInput(allowCustomer);
            entity.setFixedQuantity(fixedQty);
            entity.setFixedTextValue(fixedText);
            retainedConfigIds.add(config.getConfigId());
        }

        tier.getTierRules().removeIf(
                tr -> tr.getConfig() == null || !retainedConfigIds.contains(tr.getConfig().getConfigId()));
        return derivedIncluded;
    }

    private void validateBundledOptions(String tierCode, Set<CommissionPriceOptionEntity> included, boolean active) {
        Set<Long> singleSelectRules = new HashSet<>();
        for (CommissionPriceOptionEntity option : included) {
            CommissionPriceConfigEntity rule = option.getConfig();
            SelectionType type = rule != null ? rule.getSelectionType() : null;
            if (type != SelectionType.SINGLE_SELECT && type != SelectionType.MULTI_SELECT) {
                throw new InvalidRuleConfigurationException(String.format(
                        "Preset '%s' can only bundle options of SINGLE_SELECT or MULTI_SELECT rules (option ID %d).",
                        tierCode, option.getOptionId()));
            }
            if (type == SelectionType.SINGLE_SELECT && !singleSelectRules.add(rule.getConfigId())) {
                throw new InvalidRuleConfigurationException(String.format(
                        "Preset '%s' bundles more than one option of single-select rule '%s'.",
                        tierCode, rule.getRuleKey()));
            }
            if (active) {
                requireActive(tierCode, option);
            }
        }
    }

    private void validateTriggerOptions(String tierCode, Set<CommissionPriceOptionEntity> triggers, boolean active) {
        if (active) {
            triggers.forEach(option -> requireActive(tierCode, option));
        }
    }

    private void requireActive(String tierCode, CommissionPriceOptionEntity option) {
        if (!option.isActive() || option.getConfig() == null || !option.getConfig().isActive()) {
            throw new InvalidRuleConfigurationException(String.format(
                    "Preset '%s' references inactive option ID %d.", tierCode, option.getOptionId()));
        }
    }

    private Map<Long, CommissionPriceOptionEntity> loadOptions(List<UpdateCommissionPresetsRequest.Preset> items) {
        Set<Long> ids = new HashSet<>();
        for (UpdateCommissionPresetsRequest.Preset item : items) {
            ids.addAll(nullToEmpty(item.includedOptionIds()));
            ids.addAll(nullToEmpty(item.triggerOptionIds()));
            if (item.ruleConfigs() != null) {
                for (UpdateCommissionPresetsRequest.TierRuleConfig rc : item.ruleConfigs()) {
                    if (rc.enabled()) {
                        ids.addAll(nullToEmpty(rc.includedOptionIds()));
                    }
                }
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, CommissionPriceOptionEntity> found = new HashMap<>();
        optionRepository.findAllById(ids).forEach(option -> found.put(option.getOptionId(), option));
        ids.stream().filter(id -> !found.containsKey(id)).sorted().findFirst().ifPresent(id -> {
            throw new InvalidRuleConfigurationException(String.format("Option with ID %d does not exist.", id));
        });
        return found;
    }

    private Map<Long, CommissionPriceConfigEntity> loadConfigs(List<UpdateCommissionPresetsRequest.Preset> items) {
        Set<Long> configIds = new HashSet<>();
        for (UpdateCommissionPresetsRequest.Preset item : items) {
            if (item.ruleConfigs() != null) {
                for (UpdateCommissionPresetsRequest.TierRuleConfig rc : item.ruleConfigs()) {
                    configIds.add(rc.configId());
                }
            }
        }
        if (configIds.isEmpty() || configRepository == null) {
            return Map.of();
        }
        Map<Long, CommissionPriceConfigEntity> found = new HashMap<>();
        configRepository.findAllById(configIds).forEach(cfg -> found.put(cfg.getConfigId(), cfg));
        configIds.stream().filter(id -> !found.containsKey(id)).sorted().findFirst().ifPresent(id -> {
            throw new InvalidRuleConfigurationException(String.format("Pricing rule config with ID %d does not exist.", id));
        });
        return found;
    }

    private static Set<CommissionPriceOptionEntity> resolve(List<Long> ids, Map<Long, CommissionPriceOptionEntity> optionsById) {
        return nullToEmpty(ids).stream()
                .map(optionsById::get)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static void rejectDuplicateCodes(List<UpdateCommissionPresetsRequest.Preset> items) {
        Set<String> seen = new HashSet<>();
        for (UpdateCommissionPresetsRequest.Preset item : items) {
            if (!seen.add(normalize(item.tierCode()))) {
                throw new InvalidRuleConfigurationException(
                        String.format("Tier code '%s' is listed more than once.", normalize(item.tierCode())));
            }
        }
    }

    private static CommissionPricingTierEntity newTier(String code, boolean custom) {
        return CommissionPricingTierEntity.builder()
                .tierCode(code)
                .isCustom(custom)
                .includedOptions(new HashSet<>())
                .triggerOptions(new HashSet<>())
                .tierRules(new HashSet<>())
                .build();
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static <T> Collection<T> nullToEmpty(Collection<T> values) {
        return values == null ? List.of() : values;
    }
}

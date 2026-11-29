package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.response.ManagementPricingRuleResponse;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceOptionRepository;
import com.lumintra.backend.commission.api.response.ManagementCommissionPricingResponse;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.mapper.CommissionPricingMapper;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetManagementCommissionPricingUseCase {

    private final CommissionPricingTierRepository tierRepository;
    private final CommissionPriceConfigRepository configRepository;
    private final CommissionPricingMapper pricingMapper;
    private final CommissionPriceOptionRepository optionRepository;

    public ManagementCommissionPricingResponse execute() {
        return execute(false);
    }

    /**
     * PERF-22: with {@code expandRules} the response also carries every rule detail (options, parent rule/option
     * codes), replacing one GET /rules/{ruleId} per rule. Options are fetched with the rules and parent options in
     * one batch.
     */
    public ManagementCommissionPricingResponse execute(boolean expandRules) {
        List<CommissionPricingTierEntity> allTiers = tierRepository.findAllByOrderByDisplayOrderAsc();

        CommissionPricingTierEntity activeCustomTier = allTiers.stream()
                .filter(t -> t.isCustom() && t.isActive())
                .findFirst()
                .orElse(null);

        List<CommissionPriceConfigEntity> allConfigs = expandRules
                ? configRepository.findAllWithOptionsOrderByDisplayOrderAsc()
                : configRepository.findAllByOrderByDisplayOrderAsc();

        ManagementCommissionPricingResponse overview =
                pricingMapper.toManagementPricingResponse(allTiers, activeCustomTier, allConfigs);
        if (!expandRules) {
            return overview;
        }

        Set<Long> parentOptionIds = allConfigs.stream()
                .map(CommissionPriceConfigEntity::getDependsOnOptionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, CommissionPriceOptionEntity> parentsById = parentOptionIds.isEmpty()
                ? Map.of()
                : optionRepository.findAllById(parentOptionIds).stream()
                        .collect(Collectors.toMap(CommissionPriceOptionEntity::getOptionId, Function.identity()));
        List<ManagementPricingRuleResponse> details = allConfigs.stream()
                .map(config -> pricingMapper.toManagementRuleDetail(
                        config,
                        config.getDependsOnOptionId() == null ? null : parentsById.get(config.getDependsOnOptionId())))
                .toList();

        return new ManagementCommissionPricingResponse(overview.tiers(), overview.rules(), details);
    }
}

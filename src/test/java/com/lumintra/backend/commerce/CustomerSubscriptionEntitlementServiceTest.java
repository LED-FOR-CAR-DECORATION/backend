package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.api.response.CustomerActiveSubscriptionResponse;
import com.lumintra.backend.commerce.application.CustomerSubscriptionEntitlementService;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CustomerSubscriptionEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.model.SubscriptionDetailSnapshot;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import com.lumintra.backend.store.domain.service.SubscriptionLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerSubscriptionEntitlementServiceTest {

    @Mock
    private CustomerSubscriptionRepository customerSubscriptionRepository;

    @Mock
    private SubscriptionLookupService subscriptionLookupService;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private ProductLookupService productLookupService;

    @InjectMocks
    private CustomerSubscriptionEntitlementService service;

    @Test
    @DisplayName("Lifetime subscription grants mobile profiles, DIY designs, and commission revisions without all-access characters")
    void lifetimePlan_grantsQuotasWithoutAllAccessCharacters() {
        CustomerSubscriptionEntity entity = CustomerSubscriptionEntity.createActive(42L, 16L, null);
        ReflectionTestUtils.setField(entity, "subscriptionId", 1L);
        ReflectionTestUtils.setField(entity, "activatedAt", Instant.now().minus(5, ChronoUnit.DAYS));

        when(customerSubscriptionRepository.findByCustomerIdAndStatusOrderByActivatedAtDesc(42L, "ACTIVE"))
                .thenReturn(List.of(entity));
        when(subscriptionLookupService.findByProductIds(Set.of(16L)))
                .thenReturn(Map.of(16L, new SubscriptionDetailSnapshot(
                        16L, "VIP_ULTIMATE_LIFETIME", "Gói Cao Cấp",
                        true, null, false, 10, 20, 20
                )));

        assertThat(service.hasActiveAllAccessCharacters(42L)).isFalse();
        assertThat(service.findActiveAllAccessSubscription(42L)).isEmpty();
        Optional<CustomerActiveSubscriptionResponse> active = service.findActiveSubscription(42L);
        assertThat(active).isPresent();
        assertThat(active.get().allAccessCharacters()).isFalse();
        assertThat(active.get().planCode()).isEqualTo("VIP_ULTIMATE_LIFETIME");
        assertThat(active.get().maxMobileProfiles()).isEqualTo(20);
        assertThat(active.get().maxDiyDesigns()).isEqualTo(20);
        assertThat(service.findMaxDiyDesigns(42L)).isEqualTo(20);
    }

    @Test
    @DisplayName("Expired time-limited plan falls back to default mobile profile and DIY design quotas")
    void expiredPlan_fallsBackToDefaultQuotas() {
        CustomerSubscriptionEntity activeStandard = CustomerSubscriptionEntity.createActive(42L, 17L, null, 3);
        activeStandard.setLifetime(false);
        ReflectionTestUtils.setField(activeStandard, "subscriptionId", 2L);
        ReflectionTestUtils.setField(activeStandard, "activatedAt", Instant.now().minus(2, ChronoUnit.DAYS));

        when(customerSubscriptionRepository.findByCustomerIdAndStatusOrderByActivatedAtDesc(42L, "ACTIVE"))
                .thenReturn(List.of(activeStandard));
        when(subscriptionLookupService.findByProductIds(Set.of(17L)))
                .thenReturn(Map.of(17L, new SubscriptionDetailSnapshot(
                        17L, "VIP_STANDARD_30D", "Gói Tiêu Chuẩn",
                        false, 30, false, 3, 5, 5
                )));

        assertThat(service.hasActiveAllAccessCharacters(42L)).isFalse();
        assertThat(service.findActiveSubscription(42L)).isPresent();
        assertThat(service.findMaxMobileProfiles(42L)).isEqualTo(5);
        assertThat(service.findMaxDiyDesigns(42L)).isEqualTo(5);

        // Expired 30-day plan should not be returned as active and falls back to default 3
        CustomerSubscriptionEntity expiredPlan = CustomerSubscriptionEntity.createActive(43L, 18L, null);
        expiredPlan.setLifetime(false);
        ReflectionTestUtils.setField(expiredPlan, "subscriptionId", 3L);
        ReflectionTestUtils.setField(expiredPlan, "activatedAt", Instant.now().minus(40, ChronoUnit.DAYS));

        when(customerSubscriptionRepository.findByCustomerIdAndStatusOrderByActivatedAtDesc(43L, "ACTIVE"))
                .thenReturn(List.of(expiredPlan));
        when(subscriptionLookupService.findByProductIds(Set.of(18L)))
                .thenReturn(Map.of(18L, new SubscriptionDetailSnapshot(
                        18L, "VIP_PRO_30D", "Gói Mở Rộng",
                        false, 30, false, 5, 10, 10
                )));

        assertThat(service.hasActiveAllAccessCharacters(43L)).isFalse();
        assertThat(service.findActiveSubscription(43L)).isEmpty();
        assertThat(service.findMaxMobileProfiles(43L)).isEqualTo(3);
        assertThat(service.findMaxDiyDesigns(43L)).isEqualTo(3);
    }

    @Test
    @DisplayName("Tier-based subscriptions use highest active allowance without all-access credit deduction")
    void tierBasedPlans_useHighestAllowanceWithoutUpgradeCreditDeduction() {
        CustomerSubscriptionEntity standard30d = CustomerSubscriptionEntity.createActive(42L, 17L, null, 3);
        standard30d.setLifetime(false);
        ReflectionTestUtils.setField(standard30d, "subscriptionId", 11L);
        ReflectionTestUtils.setField(standard30d, "activatedAt", Instant.now().minus(2, ChronoUnit.DAYS));

        CustomerSubscriptionEntity pro30d = CustomerSubscriptionEntity.createActive(42L, 18L, null, 5);
        pro30d.setLifetime(false);
        ReflectionTestUtils.setField(pro30d, "subscriptionId", 12L);
        ReflectionTestUtils.setField(pro30d, "activatedAt", Instant.now().minus(1, ChronoUnit.DAYS));

        when(customerSubscriptionRepository.findByCustomerIdAndStatusOrderByActivatedAtDesc(42L, "ACTIVE"))
                .thenReturn(List.of(pro30d, standard30d));
        when(subscriptionLookupService.findByProductIds(Set.of(17L, 18L)))
                .thenReturn(Map.of(
                        17L, new SubscriptionDetailSnapshot(17L, "VIP_STANDARD_30D", "Gói Tiêu Chuẩn", false, 30, false, 3, 5, 5),
                        18L, new SubscriptionDetailSnapshot(18L, "VIP_PRO_30D", "Gói Mở Rộng", false, 30, false, 5, 10, 10)
                ));
        when(productLookupService.findSnapshotsByIds(Set.of(17L, 18L)))
                .thenReturn(Map.of(
                        17L, new ProductSnapshot(17L, "Gói Tiêu Chuẩn", ProductType.SUBSCRIPTION, null, new BigDecimal("399999.00"), ProductStatus.PUBLISHED),
                        18L, new ProductSnapshot(18L, "Gói Mở Rộng", ProductType.SUBSCRIPTION, null, new BigDecimal("599999.00"), ProductStatus.PUBLISHED)
                ));

        assertThat(service.findActiveSubscriptions(42L)).hasSize(2);
        assertThat(service.hasActiveAllAccessCharacters(42L)).isFalse();
        // Tier-based max: +5 free revisions per commission, 10 mobile profiles, 10 DIY designs
        assertThat(service.findMaxFreeCommissionRevisions(42L)).isEqualTo(5);
        assertThat(service.findMaxMobileProfiles(42L)).isEqualTo(10);
        assertThat(service.findMaxDiyDesigns(42L)).isEqualTo(10);

        // Already-owned plans are blocked; higher tier (19L) is allowed
        assertThat(service.isSubscriptionProductAlreadyOwned(42L, 17L)).isTrue();
        assertThat(service.isSubscriptionProductAlreadyOwned(42L, 18L)).isTrue();
        assertThat(service.isSubscriptionProductAlreadyOwned(42L, 19L)).isFalse();

        // No all-access upgrade deduction; full base price applies
        ProductSnapshot ultimateProduct = new ProductSnapshot(
                19L, "Gói Cao Cấp", ProductType.SUBSCRIPTION, null,
                new BigDecimal("1999999.00"), ProductStatus.PUBLISHED
        );
        assertThat(service.resolveEffectiveSubscriptionPrice(42L, ultimateProduct))
                .isEqualByComparingTo("1999999.00");
    }

    @Test
    @DisplayName("getCustomerSubscriptionBenefits aggregates effective mobile, DIY, and commission limits plus expired history")
    void getCustomerSubscriptionBenefits_returnsAggregatedBenefitsAndHistory() {
        CustomerSubscriptionEntity activePro = CustomerSubscriptionEntity.createActive(42L, 18L, null, 5);
        activePro.setLifetime(false);
        ReflectionTestUtils.setField(activePro, "subscriptionId", 21L);
        ReflectionTestUtils.setField(activePro, "activatedAt", Instant.now().minus(5, ChronoUnit.DAYS));

        CustomerSubscriptionEntity expiredStandard = CustomerSubscriptionEntity.createActive(42L, 17L, null, 3);
        expiredStandard.setLifetime(false);
        ReflectionTestUtils.setField(expiredStandard, "subscriptionId", 22L);
        ReflectionTestUtils.setField(expiredStandard, "activatedAt", Instant.now().minus(45, ChronoUnit.DAYS));

        when(customerSubscriptionRepository.findByCustomerIdOrderByActivatedAtDesc(42L))
                .thenReturn(List.of(activePro, expiredStandard));
        when(subscriptionLookupService.findByProductIds(Set.of(17L, 18L)))
                .thenReturn(Map.of(
                        17L, new SubscriptionDetailSnapshot(17L, "VIP_STANDARD_30D", "Gói Tiêu Chuẩn", false, 30, false, 3, 5, 5),
                        18L, new SubscriptionDetailSnapshot(18L, "VIP_PRO_30D", "Gói Mở Rộng", false, 30, false, 5, 10, 10)
                ));
        when(productLookupService.findSnapshotsByIds(Set.of(17L, 18L)))
                .thenReturn(Map.of(
                        17L, new ProductSnapshot(17L, "Gói Tiêu Chuẩn", ProductType.SUBSCRIPTION, null, new BigDecimal("399999.00"), ProductStatus.PUBLISHED),
                        18L, new ProductSnapshot(18L, "Gói Mở Rộng", ProductType.SUBSCRIPTION, null, new BigDecimal("599999.00"), ProductStatus.PUBLISHED)
                ));

        var benefits = service.getCustomerSubscriptionBenefits(42L);

        assertThat(benefits.hasActiveSubscription()).isTrue();
        assertThat(benefits.allAccessCharacters()).isFalse();
        assertThat(benefits.defaultMobileProfiles()).isEqualTo(3);
        assertThat(benefits.maxMobileProfiles()).isEqualTo(10);
        assertThat(benefits.defaultDiyDesigns()).isEqualTo(3);
        assertThat(benefits.maxDiyDesigns()).isEqualTo(10);
        assertThat(benefits.defaultCommissionRevisions()).isEqualTo(1);
        assertThat(benefits.maxCommissionRevisions()).isEqualTo(6);
        assertThat(benefits.upgradeCreditAvailable()).isEqualByComparingTo("0.00");
        assertThat(benefits.activeSubscriptions()).hasSize(1);
        assertThat(benefits.subscriptionHistory()).hasSize(1);
        assertThat(benefits.subscriptionHistory().getFirst().status()).isEqualTo("EXPIRED");
        assertThat(benefits.subscriptionHistory().getFirst().planCode()).isEqualTo("VIP_STANDARD_30D");
        assertThat(benefits.subscriptionHistory().getFirst().maxDiyDesigns()).isEqualTo(5);
    }
}

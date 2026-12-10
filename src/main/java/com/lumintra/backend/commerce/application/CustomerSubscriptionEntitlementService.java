package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.response.CustomerActiveSubscriptionResponse;
import com.lumintra.backend.commerce.api.response.CustomerSubscriptionBenefitsResponse;
import com.lumintra.backend.commerce.domain.service.CustomerSubscriptionBonusLookupService;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CustomerSubscriptionEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.model.SubscriptionDetailSnapshot;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import com.lumintra.backend.store.domain.service.SubscriptionLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomerSubscriptionEntitlementService implements CustomerSubscriptionBonusLookupService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_EXPIRED = "EXPIRED";
    private static final int DEFAULT_MOBILE_PROFILES = 3;
    private static final int DEFAULT_DIY_DESIGNS = 3;
    private static final int DEFAULT_COMMISSION_REVISIONS = 1;

    private final CustomerSubscriptionRepository customerSubscriptionRepository;
    private final SubscriptionLookupService subscriptionLookupService;
    private final OrderItemRepository orderItemRepository;
    private final ProductLookupService productLookupService;

    @Transactional(readOnly = true)
    public Optional<CustomerActiveSubscriptionResponse> findActiveSubscription(Long customerId) {
        return resolveValidActiveSubscriptions(customerId).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<CustomerActiveSubscriptionResponse> findActiveSubscriptions(Long customerId) {
        return resolveValidActiveSubscriptions(customerId);
    }

    @Transactional(readOnly = true)
    public boolean hasActiveSubscriptionForProduct(Long customerId, Long productId) {
        if (customerId == null || productId == null) {
            return false;
        }
        return resolveValidActiveSubscriptions(customerId).stream()
                .anyMatch(sub -> productId.equals(sub.productId()));
    }

    /**
     * Prevents repurchasing a subscription plan that is already active for the customer.
     */
    @Transactional(readOnly = true)
    public boolean isSubscriptionProductAlreadyOwned(Long customerId, Long productId) {
        if (customerId == null || productId == null) {
            return false;
        }
        List<CustomerActiveSubscriptionResponse> activeSubs = resolveValidActiveSubscriptions(customerId);
        if (activeSubs.isEmpty()) {
            return false;
        }
        return activeSubs.stream().anyMatch(sub -> productId.equals(sub.productId()));
    }

    /**
     * Resolves the effective purchase price for a subscription product (base price).
     */
    @Transactional(readOnly = true)
    public BigDecimal resolveEffectiveSubscriptionPrice(Long customerId, ProductSnapshot targetProduct) {
        if (targetProduct == null || targetProduct.basePrice() == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return targetProduct.basePrice().setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    @Transactional(readOnly = true)
    public int findMaxFreeCommissionRevisions(Long customerId) {
        if (customerId == null) {
            return 0;
        }
        return resolveValidActiveSubscriptions(customerId).stream()
                .mapToInt(sub -> Math.max(0, sub.maxCommissionRevisions()))
                .max()
                .orElse(0);
    }

    @Transactional(readOnly = true)
    public int findMaxMobileProfiles(Long customerId) {
        if (customerId == null) {
            return DEFAULT_MOBILE_PROFILES;
        }
        return resolveValidActiveSubscriptions(customerId).stream()
                .mapToInt(sub -> Math.max(DEFAULT_MOBILE_PROFILES, sub.maxMobileProfiles()))
                .max()
                .orElse(DEFAULT_MOBILE_PROFILES);
    }

    @Transactional(readOnly = true)
    public int findMaxDiyDesigns(Long customerId) {
        if (customerId == null) {
            return DEFAULT_DIY_DESIGNS;
        }
        return resolveValidActiveSubscriptions(customerId).stream()
                .mapToInt(sub -> Math.max(DEFAULT_DIY_DESIGNS, sub.maxDiyDesigns()))
                .max()
                .orElse(DEFAULT_DIY_DESIGNS);
    }

    @Transactional(readOnly = true)
    public CustomerSubscriptionBenefitsResponse getCustomerSubscriptionBenefits(Long customerId) {
        if (customerId == null) {
            return emptyBenefits();
        }
        List<CustomerSubscriptionEntity> allSubs =
                customerSubscriptionRepository.findByCustomerIdOrderByActivatedAtDesc(customerId);
        if (allSubs == null || allSubs.isEmpty()) {
            return emptyBenefits();
        }

        Set<Long> productIds = allSubs.stream()
                .map(CustomerSubscriptionEntity::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SubscriptionDetailSnapshot> detailsByProductId =
                productIds.isEmpty() ? Map.of() : subscriptionLookupService.findByProductIds(productIds);
        Map<Long, ProductSnapshot> productsById =
                (productIds.isEmpty() || productLookupService == null)
                        ? Map.of()
                        : Optional.ofNullable(productLookupService.findSnapshotsByIds(productIds)).orElse(Map.of());

        Set<Long> orderItemIds = allSubs.stream()
                .map(CustomerSubscriptionEntity::getOrderItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, OrderItemEntity> orderItemsById = orderItemIds.isEmpty()
                ? Map.of()
                : orderItemRepository.findWithOrderByOrderItemIdIn(orderItemIds).stream()
                        .collect(Collectors.toMap(OrderItemEntity::getOrderItemId, oi -> oi, (a, b) -> a));

        Instant now = Instant.now();
        List<CustomerActiveSubscriptionResponse> activeList = new java.util.ArrayList<>();
        List<CustomerSubscriptionBenefitsResponse.SubscriptionHistoryItem> historyList = new java.util.ArrayList<>();

        for (CustomerSubscriptionEntity sub : allSubs) {
            SubscriptionDetailSnapshot detail = detailsByProductId.get(sub.getProductId());
            ProductSnapshot product = productsById.get(sub.getProductId());
            boolean isLifetime = detail != null ? detail.isLifetime() : sub.isLifetime();
            Integer durationDays = detail != null ? detail.durationDays() : null;
            Long durationSeconds = detail != null ? detail.effectiveDurationSeconds() : null;
            Instant activatedAt = sub.getActivatedAt();
            Instant expiresAt = null;
            boolean expired = false;
            if (!isLifetime && durationSeconds != null && durationSeconds > 0 && activatedAt != null) {
                expiresAt = activatedAt.plus(durationSeconds, ChronoUnit.SECONDS);
                expired = !now.isBefore(expiresAt);
            }

            int maxCommissionRevisions = detail != null ? Math.max(0, detail.maxCommissionRevisions()) : 0;
            int maxMobileProfiles = detail != null
                    ? Math.max(DEFAULT_MOBILE_PROFILES, detail.maxMobileProfiles())
                    : DEFAULT_MOBILE_PROFILES;
            int maxDiyDesigns = detail != null
                    ? Math.max(DEFAULT_DIY_DESIGNS, detail.maxDiyDesigns())
                    : DEFAULT_DIY_DESIGNS;

            Long orderId = null;
            BigDecimal paidPrice = null;
            if (sub.getOrderItemId() != null) {
                OrderItemEntity orderItem = orderItemsById.get(sub.getOrderItemId());
                if (orderItem != null) {
                    if (orderItem.getOrder() != null) {
                        orderId = orderItem.getOrder().getOrderId();
                    }
                    paidPrice = orderItem.getUnitPrice();
                }
            }
            if (paidPrice == null && product != null) {
                paidPrice = product.basePrice();
            }

            boolean isActiveStatus = STATUS_ACTIVE.equalsIgnoreCase(sub.getStatus());
            if (isActiveStatus && !expired) {
                activeList.add(new CustomerActiveSubscriptionResponse(
                        sub.getSubscriptionId(),
                        sub.getProductId(),
                        orderId,
                        detail != null ? detail.planCode() : null,
                        detail != null ? detail.planName() : null,
                        isLifetime,
                        durationDays,
                        false,
                        maxCommissionRevisions,
                        maxCommissionRevisions,
                        maxMobileProfiles,
                        maxDiyDesigns,
                        activatedAt,
                        expiresAt,
                        paidPrice,
                        isLifetime ? null : durationSeconds,
                        detail != null ? detail.memberTier() : null
                ));
            } else {
                String resolvedStatus = (isActiveStatus && expired) ? STATUS_EXPIRED : sub.getStatus();
                historyList.add(new CustomerSubscriptionBenefitsResponse.SubscriptionHistoryItem(
                        sub.getSubscriptionId(),
                        sub.getProductId(),
                        orderId,
                        detail != null ? detail.planCode() : null,
                        detail != null ? detail.planName() : null,
                        isLifetime,
                        durationDays,
                        false,
                        maxCommissionRevisions,
                        maxMobileProfiles,
                        maxDiyDesigns,
                        resolvedStatus,
                        activatedAt,
                        expiresAt,
                        paidPrice,
                        isLifetime ? null : durationSeconds,
                        detail != null ? detail.memberTier() : null
                ));
            }
        }

        int effectiveMobileProfiles = activeList.stream()
                .mapToInt(sub -> Math.max(DEFAULT_MOBILE_PROFILES, sub.maxMobileProfiles()))
                .max()
                .orElse(DEFAULT_MOBILE_PROFILES);
        int effectiveDiyDesigns = activeList.stream()
                .mapToInt(sub -> Math.max(DEFAULT_DIY_DESIGNS, sub.maxDiyDesigns()))
                .max()
                .orElse(DEFAULT_DIY_DESIGNS);
        int bonusCommissionRevisions = activeList.stream()
                .mapToInt(sub -> Math.max(0, sub.maxCommissionRevisions()))
                .max()
                .orElse(0);
        int effectiveCommissionRevisions = DEFAULT_COMMISSION_REVISIONS + bonusCommissionRevisions;
        BigDecimal upgradeCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new CustomerSubscriptionBenefitsResponse(
                !activeList.isEmpty(),
                false,
                DEFAULT_MOBILE_PROFILES,
                effectiveMobileProfiles,
                DEFAULT_DIY_DESIGNS,
                effectiveDiyDesigns,
                DEFAULT_COMMISSION_REVISIONS,
                effectiveCommissionRevisions,
                upgradeCredit,
                List.copyOf(activeList),
                List.copyOf(historyList)
        );
    }

    private CustomerSubscriptionBenefitsResponse emptyBenefits() {
        return new CustomerSubscriptionBenefitsResponse(
                false,
                false,
                DEFAULT_MOBILE_PROFILES,
                DEFAULT_MOBILE_PROFILES,
                DEFAULT_DIY_DESIGNS,
                DEFAULT_DIY_DESIGNS,
                DEFAULT_COMMISSION_REVISIONS,
                DEFAULT_COMMISSION_REVISIONS,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                List.of(),
                List.of()
        );
    }

    private List<CustomerActiveSubscriptionResponse> resolveValidActiveSubscriptions(Long customerId) {
        if (customerId == null) {
            return List.of();
        }
        List<CustomerSubscriptionEntity> activeSubs =
                customerSubscriptionRepository.findByCustomerIdAndStatusOrderByActivatedAtDesc(customerId, STATUS_ACTIVE);
        if (activeSubs == null || activeSubs.isEmpty()) {
            return List.of();
        }

        Set<Long> productIds = activeSubs.stream()
                .map(CustomerSubscriptionEntity::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SubscriptionDetailSnapshot> detailsByProductId =
                productIds.isEmpty() ? Map.of() : subscriptionLookupService.findByProductIds(productIds);
        Map<Long, ProductSnapshot> productsById =
                (productIds.isEmpty() || productLookupService == null)
                        ? Map.of()
                        : Optional.ofNullable(productLookupService.findSnapshotsByIds(productIds)).orElse(Map.of());

        Set<Long> orderItemIds = activeSubs.stream()
                .map(CustomerSubscriptionEntity::getOrderItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, OrderItemEntity> orderItemsById = orderItemIds.isEmpty()
                ? Map.of()
                : orderItemRepository.findWithOrderByOrderItemIdIn(orderItemIds).stream()
                        .collect(Collectors.toMap(OrderItemEntity::getOrderItemId, oi -> oi, (a, b) -> a));

        Instant now = Instant.now();
        return activeSubs.stream()
                .map(sub -> toResponseIfValid(
                        sub,
                        detailsByProductId.get(sub.getProductId()),
                        productsById.get(sub.getProductId()),
                        orderItemsById,
                        now))
                .flatMap(Optional::stream)
                .toList();
    }

    private Optional<CustomerActiveSubscriptionResponse> toResponseIfValid(
            CustomerSubscriptionEntity sub,
            SubscriptionDetailSnapshot detail,
            ProductSnapshot product,
            Map<Long, OrderItemEntity> orderItemsById,
            Instant now) {
        boolean isLifetime = detail != null ? detail.isLifetime() : sub.isLifetime();
        Integer durationDays = detail != null ? detail.durationDays() : null;
        Long durationSeconds = detail != null ? detail.effectiveDurationSeconds() : null;
        Instant activatedAt = sub.getActivatedAt();
        Instant expiresAt = null;
        if (!isLifetime && durationSeconds != null && durationSeconds > 0 && activatedAt != null) {
            expiresAt = activatedAt.plus(durationSeconds, ChronoUnit.SECONDS);
            if (!now.isBefore(expiresAt)) {
                return Optional.empty();
            }
        }

        int maxCommissionRevisions = detail != null ? Math.max(0, detail.maxCommissionRevisions()) : 0;
        int maxMobileProfiles = detail != null ? Math.max(DEFAULT_MOBILE_PROFILES, detail.maxMobileProfiles()) : DEFAULT_MOBILE_PROFILES;
        int maxDiyDesigns = detail != null ? Math.max(DEFAULT_DIY_DESIGNS, detail.maxDiyDesigns()) : DEFAULT_DIY_DESIGNS;

        Long orderId = null;
        BigDecimal paidPrice = null;
        if (sub.getOrderItemId() != null) {
            OrderItemEntity orderItem = orderItemsById.get(sub.getOrderItemId());
            if (orderItem != null) {
                if (orderItem.getOrder() != null) {
                    orderId = orderItem.getOrder().getOrderId();
                }
                paidPrice = orderItem.getUnitPrice();
            }
        }
        if (paidPrice == null && product != null) {
            paidPrice = product.basePrice();
        }

        return Optional.of(new CustomerActiveSubscriptionResponse(
                sub.getSubscriptionId(),
                sub.getProductId(),
                orderId,
                detail != null ? detail.planCode() : null,
                detail != null ? detail.planName() : null,
                isLifetime,
                durationDays,
                false,
                maxCommissionRevisions,
                maxCommissionRevisions,
                maxMobileProfiles,
                maxDiyDesigns,
                activatedAt,
                expiresAt,
                paidPrice,
                isLifetime ? null : durationSeconds,
                        detail != null ? detail.memberTier() : null
        ));
    }
}

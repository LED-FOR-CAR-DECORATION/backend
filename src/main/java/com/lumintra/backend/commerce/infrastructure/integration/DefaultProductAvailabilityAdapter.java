package com.lumintra.backend.commerce.infrastructure.integration;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.commerce.application.CustomerSubscriptionEntitlementService;
import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.model.BundleCheckoutInspection;
import com.lumintra.backend.commerce.domain.model.BundleComposition;
import com.lumintra.backend.commerce.domain.service.ProductAvailabilityPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OwnedCharacterEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OwnedCharacterRepository;
import com.lumintra.backend.device.domain.service.LedStockLookupService;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Persistence-backed adapter implementing ProductAvailabilityPort by querying Device,
 * Character, Store (Bundle), and Commerce ownership read boundaries.
 */
@Component
@RequiredArgsConstructor
public class DefaultProductAvailabilityAdapter implements ProductAvailabilityPort {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_PUBLISHED = "PUBLISHED";

    private final LedStockLookupService ledStockLookupService;
    private final CharacterLookupService characterLookupService;
    private final BundleLookupService bundleLookupService;
    private final OwnedCharacterRepository ownedCharacterRepository;
    private final CustomerSubscriptionRepository customerSubscriptionRepository;
    private final CustomerSubscriptionEntitlementService customerSubscriptionEntitlementService;

    @Override
    public boolean hasSufficientLedStock(Long productId, int requestedQuantity) {
        if (productId == null || requestedQuantity <= 0) {
            return false;
        }
        return ledStockLookupService.findStockByProductId(productId)
                .map(stock -> stock >= requestedQuantity)
                .orElse(false);
    }

    @Override
    public boolean isDigitalProductOwned(Long customerId, Long productId, ProductType productType) {
        if (customerId == null || productId == null || productType == null) {
            return false;
        }

        if (productType == ProductType.CHARACTER) {
            boolean directlyOwned = characterLookupService.findVersionIdByProductId(productId)
                    .map(versionId -> ownedCharacterRepository.existsByCustomerIdAndVersionIdAndIsRevokedFalse(customerId, versionId))
                    .orElse(false);
            return directlyOwned || customerSubscriptionEntitlementService.hasActiveAllAccessCharacters(customerId);
        }

        if (productType == ProductType.SUBSCRIPTION) {
            return customerSubscriptionEntitlementService.isSubscriptionProductAlreadyOwned(customerId, productId);
        }

        return false;
    }

    @Override
    public AvailabilityCheckResult evaluateBundleAvailability(Long customerId, Long productId, int requestedQuantity) {
        BundleCheckoutInspection inspection = inspectBundleForCheckout(customerId, productId, requestedQuantity);
        if (!inspection.available()) {
            return AvailabilityCheckResult.unavailable(inspection.unavailableReason());
        }
        return AvailabilityCheckResult.availableResult();
    }

    @Override
    public BundleCheckoutInspection inspectBundleForCheckout(Long customerId, Long productId, int requestedQuantity) {
        if (productId == null || requestedQuantity <= 0) {
            return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        Optional<BundleSnapshot> bundleOpt = bundleLookupService.findByProductId(productId);
        if (bundleOpt.isEmpty()) {
            return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        BundleSnapshot bundle = bundleOpt.get();
        if (bundle.status() != null
                && !STATUS_PUBLISHED.equalsIgnoreCase(bundle.status())
                && !STATUS_ACTIVE.equalsIgnoreCase(bundle.status())) {
            return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        Instant now = Instant.now();
        if ((bundle.startAt() != null && now.isBefore(bundle.startAt()))
                || (bundle.endAt() != null && now.isAfter(bundle.endAt()))) {
            return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        Set<Long> versionIds = bundle.items().stream()
                .filter(item -> item.itemType() == BundleItemType.CHARACTER && item.versionId() != null)
                .map(BundleSnapshot.BundleItemSnapshot::versionId)
                .collect(Collectors.toSet());

        // Complete-Your-Bundle: only permanently owned characters (not temporary all-access subscriptions)
        // are excluded from the bundle. Physical LEDs are never treated as already owned.
        Set<Long> ownedVersionIds = resolvePermanentlyOwnedVersionIds(customerId, versionIds);
        Set<Long> unownedVersionIds = new HashSet<>(versionIds);
        unownedVersionIds.removeAll(ownedVersionIds);

        Map<Long, Long> requiredStockByModelId = new HashMap<>();
        for (BundleSnapshot.BundleItemSnapshot item : bundle.items()) {
            if (item.itemType() == BundleItemType.LED && item.modelId() != null) {
                long required = (long) item.quantity() * requestedQuantity;
                requiredStockByModelId.merge(item.modelId(), required, Long::sum);
            }
        }

        boolean containsPhysicalLed = !requiredStockByModelId.isEmpty();
        if (!containsPhysicalLed && !versionIds.isEmpty() && unownedVersionIds.isEmpty()) {
            return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_ALREADY_OWNED);
        }

        if (containsPhysicalLed) {
            Map<Long, Long> availableStocks = ledStockLookupService.findStocksByModelIds(requiredStockByModelId.keySet());
            for (Map.Entry<Long, Long> entry : requiredStockByModelId.entrySet()) {
                long available = availableStocks.getOrDefault(entry.getKey(), 0L);
                if (available < entry.getValue()) {
                    return BundleCheckoutInspection.unavailable(AvailabilityCheckResult.REASON_OUT_OF_STOCK);
                }
            }
        }

        return BundleCheckoutInspection.valid(containsPhysicalLed, Map.copyOf(requiredStockByModelId), unownedVersionIds);
    }

    @Override
    public BundleComposition findBundleComposition(Long productId) {
        return bundleLookupService.findByProductId(productId)
                .map(bundle -> new BundleComposition(
                        bundle.items().stream().anyMatch(item -> item.itemType() == BundleItemType.CHARACTER),
                        bundle.items().stream().anyMatch(item -> item.itemType() == BundleItemType.LED)))
                .orElse(BundleComposition.EMPTY);
    }

    @Override
    public Optional<Long> findCharacterVersionId(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return characterLookupService.findVersionIdByProductId(productId);
    }

    @Override
    public Optional<Long> findAvailableStock(ProductSnapshot product) {
        if (product == null || product.productId() == null || product.productType() == null) {
            return Optional.empty();
        }

        if (product.productType() == ProductType.LED) {
            long stock = ledStockLookupService.findStockByProductId(product.productId()).orElse(0L);
            return Optional.of(Math.max(0L, stock));
        }

        if (product.productType() == ProductType.BUNDLE) {
            Map<Long, Long> requiredPerUnit = findRequiredLedModelsPerUnit(product);
            if (requiredPerUnit.isEmpty()) {
                return Optional.empty();
            }
            Map<Long, Long> stocksByModelId = ledStockLookupService.findStocksByModelIds(requiredPerUnit.keySet());
            long minBundles = Long.MAX_VALUE;
            for (Map.Entry<Long, Long> entry : requiredPerUnit.entrySet()) {
                long perUnit = Math.max(1L, entry.getValue());
                long available = Math.max(0L, stocksByModelId.getOrDefault(entry.getKey(), 0L));
                minBundles = Math.min(minBundles, available / perUnit);
            }
            return Optional.of(minBundles == Long.MAX_VALUE ? 0L : minBundles);
        }

        return Optional.empty();
    }

    @Override
    public Map<Long, Long> findRequiredLedModelsPerUnit(ProductSnapshot product) {
        if (product == null || product.productId() == null || product.productType() == null) {
            return Collections.emptyMap();
        }

        if (product.productType() == ProductType.LED) {
            return ledStockLookupService.findModelIdByProductId(product.productId())
                    .map(modelId -> Map.of(modelId, 1L))
                    .orElse(Collections.emptyMap());
        }

        if (product.productType() == ProductType.BUNDLE) {
            Optional<BundleSnapshot> bundleOpt = bundleLookupService.findByProductId(product.productId());
            if (bundleOpt.isEmpty() || bundleOpt.get().items() == null) {
                return Collections.emptyMap();
            }
            Map<Long, Long> requiredPerUnit = new HashMap<>();
            for (BundleSnapshot.BundleItemSnapshot item : bundleOpt.get().items()) {
                if (item.itemType() == BundleItemType.LED && item.modelId() != null && item.quantity() > 0) {
                    requiredPerUnit.merge(item.modelId(), (long) item.quantity(), Long::sum);
                }
            }
            return requiredPerUnit.isEmpty() ? Collections.emptyMap() : Map.copyOf(requiredPerUnit);
        }

        return Collections.emptyMap();
    }

    @Override
    public Map<Long, Long> findLedStocksByModelIds(Collection<Long> modelIds) {
        if (modelIds == null || modelIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return ledStockLookupService.findStocksByModelIds(modelIds);
    }

    @Override
    public BigDecimal resolveEffectiveUnitPrice(Long customerId, ProductSnapshot product) {
        if (product == null) {
            return BigDecimal.ZERO;
        }
        if (product.productType() == ProductType.SUBSCRIPTION) {
            return customerSubscriptionEntitlementService.resolveEffectiveSubscriptionPrice(customerId, product);
        }
        if (product.productType() == ProductType.BUNDLE) {
            return resolveEffectiveBundlePrice(customerId, product);
        }
        return product.basePrice();
    }

    /**
     * Complete-Your-Bundle proportional pricing (Steam model):
     * keeps the exact bundle discount ratio on all remaining unowned items
     * (all physical LEDs + all permanently unowned characters), rounded HALF_UP to whole VND.
     */
    private BigDecimal resolveEffectiveBundlePrice(Long customerId, ProductSnapshot product) {
        BigDecimal fallbackPrice = product.basePrice() != null ? product.basePrice() : BigDecimal.ZERO;
        if (customerId == null || product.productId() == null) {
            return fallbackPrice;
        }

        Optional<BundleSnapshot> bundleOpt = bundleLookupService.findByProductId(product.productId());
        if (bundleOpt.isEmpty()) {
            return fallbackPrice;
        }

        BundleSnapshot bundle = bundleOpt.get();
        BigDecimal bundlePrice = bundle.bundlePrice() != null ? bundle.bundlePrice() : fallbackPrice;
        if (bundle.items() == null || bundle.items().isEmpty()) {
            return bundlePrice;
        }

        Set<Long> versionIds = bundle.items().stream()
                .filter(item -> item.itemType() == BundleItemType.CHARACTER && item.versionId() != null)
                .map(BundleSnapshot.BundleItemSnapshot::versionId)
                .collect(Collectors.toSet());

        if (versionIds.isEmpty()) {
            return bundlePrice;
        }

        Set<Long> ownedVersionIds = resolvePermanentlyOwnedVersionIds(customerId, versionIds);
        if (ownedVersionIds.isEmpty()) {
            return bundlePrice;
        }

        boolean allItemsHaveRetailPrice = true;
        BigDecimal totalRetail = BigDecimal.ZERO;
        BigDecimal remainingRetail = BigDecimal.ZERO;
        int totalUnits = 0;
        int remainingUnits = 0;

        for (BundleSnapshot.BundleItemSnapshot item : bundle.items()) {
            int qty = Math.max(1, item.quantity());
            boolean isOwnedChar = item.itemType() == BundleItemType.CHARACTER
                    && item.versionId() != null
                    && ownedVersionIds.contains(item.versionId());

            totalUnits += qty;
            if (!isOwnedChar) {
                remainingUnits += qty;
            }

            if (item.unitPrice() == null || item.unitPrice().compareTo(BigDecimal.ZERO) <= 0) {
                allItemsHaveRetailPrice = false;
            } else {
                BigDecimal lineRetail = item.unitPrice().multiply(BigDecimal.valueOf(qty));
                totalRetail = totalRetail.add(lineRetail);
                if (!isOwnedChar) {
                    remainingRetail = remainingRetail.add(lineRetail);
                }
            }
        }

        if (remainingUnits <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        if (allItemsHaveRetailPrice && totalRetail.compareTo(BigDecimal.ZERO) > 0) {
            return bundlePrice
                    .multiply(remainingRetail)
                    .divide(totalRetail, 0, RoundingMode.HALF_UP)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        // Fallback if component retail prices are missing: prorate by unit count
        if (totalUnits > 0) {
            return bundlePrice
                    .multiply(BigDecimal.valueOf(remainingUnits))
                    .divide(BigDecimal.valueOf(totalUnits), 0, RoundingMode.HALF_UP)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        return bundlePrice;
    }

    private Set<Long> resolvePermanentlyOwnedVersionIds(Long customerId, Set<Long> versionIds) {
        if (customerId == null || versionIds == null || versionIds.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> directMatches = ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(customerId, versionIds);
        Set<Long> resolved = directMatches != null ? new HashSet<>(directMatches) : new HashSet<>();
        if (resolved.size() >= versionIds.size()) {
            return resolved;
        }

        // Also match by characterId across versions (e.g., customer owns v1 while bundle references v2).
        List<OwnedCharacterEntity> allOwned =
                ownedCharacterRepository.findByCustomerIdAndIsRevokedFalseOrderByGrantedAtDesc(customerId);
        if (allOwned == null || allOwned.isEmpty()) {
            return resolved;
        }

        Set<Long> unmatchedBundleVersionIds = new HashSet<>(versionIds);
        unmatchedBundleVersionIds.removeAll(resolved);

        Set<Long> allOwnedVersionIds = allOwned.stream()
                .map(OwnedCharacterEntity::getVersionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (allOwnedVersionIds.isEmpty()) {
            return resolved;
        }

        Set<Long> lookupVersionIds = new HashSet<>(unmatchedBundleVersionIds);
        lookupVersionIds.addAll(allOwnedVersionIds);
        Map<Long, CharacterVersionSnapshot> detailsByVersionId =
                characterLookupService.findDetailsByVersionIds(lookupVersionIds);
        if (detailsByVersionId == null || detailsByVersionId.isEmpty()) {
            return resolved;
        }

        Set<Long> ownedCharacterIds = allOwnedVersionIds.stream()
                .map(detailsByVersionId::get)
                .filter(Objects::nonNull)
                .map(CharacterVersionSnapshot::characterId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ownedCharacterIds.isEmpty()) {
            return resolved;
        }

        for (Long bundleVersionId : unmatchedBundleVersionIds) {
            CharacterVersionSnapshot bundleVersion = detailsByVersionId.get(bundleVersionId);
            if (bundleVersion != null
                    && bundleVersion.characterId() != null
                    && ownedCharacterIds.contains(bundleVersion.characterId())) {
                resolved.add(bundleVersionId);
            }
        }
        return resolved;
    }
}

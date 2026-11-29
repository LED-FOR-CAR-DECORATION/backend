package com.lumintra.backend.commerce.domain.service;

import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.model.BundleComposition;
import com.lumintra.backend.commerce.domain.model.CartItemLimits;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CartItemAvailabilityService {

    private final ProductAvailabilityPort productAvailabilityPort;

    public BigDecimal resolveEffectiveUnitPrice(Long customerId, ProductSnapshot product) {
        if (product == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal resolved = productAvailabilityPort.resolveEffectiveUnitPrice(customerId, product);
        return resolved != null ? resolved : product.basePrice();
    }

    public AvailabilityCheckResult evaluate(Long customerId, ProductSnapshot product, int requestedQuantity) {
        if (product == null) {
            return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        if (product.status() == ProductStatus.ARCHIVED) {
            return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_PRODUCT_ARCHIVED);
        }

        if (product.status() != ProductStatus.PUBLISHED) {
            return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_PRODUCT_UNAVAILABLE);
        }

        if (product.productType() == ProductType.LED
                && !productAvailabilityPort.hasSufficientLedStock(product.productId(), requestedQuantity)) {
            return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_OUT_OF_STOCK);
        }

        if ((product.productType() == ProductType.CHARACTER || product.productType() == ProductType.SUBSCRIPTION)
                && productAvailabilityPort.isDigitalProductOwned(customerId, product.productId(), product.productType())) {
            return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_ALREADY_OWNED);
        }

        if (product.productType() == ProductType.BUNDLE) {
            if (requestedQuantity > 1 && bundleComposition(product.productId()).containsCharacter()) {
                return AvailabilityCheckResult.unavailable(AvailabilityCheckResult.REASON_QUANTITY_LIMIT);
            }
            return productAvailabilityPort.evaluateBundleAvailability(customerId, product.productId(), requestedQuantity);
        }

        return AvailabilityCheckResult.availableResult();
    }

    /**
     * Characters and subscriptions are owned once, so a bundle that includes a character can only be bought once
     * per order as well; LED and LED-only bundles are limited by stock alone.
     */
    public CartItemLimits resolveLimits(ProductSnapshot product) {
        if (product == null || product.productType() == null) {
            return CartItemLimits.UNLIMITED_DIGITAL;
        }
        return switch (product.productType()) {
            case CHARACTER, SUBSCRIPTION -> CartItemLimits.SINGLE_DIGITAL;
            case LED -> CartItemLimits.HARDWARE;
            case BUNDLE -> {
                BundleComposition composition = bundleComposition(product.productId());
                yield new CartItemLimits(composition.containsCharacter() ? 1 : null, composition.containsLed());
            }
        };
    }

    /** Limits of every product in the cart, keyed by product id. */
    public Map<Long, CartItemLimits> resolveLimits(Map<Long, ProductSnapshot> productsById) {
        Map<Long, CartItemLimits> limits = new HashMap<>();
        productsById.forEach((productId, product) -> limits.put(productId, resolveLimits(product)));
        return limits;
    }

    /** Whether a bundle may only be bought once because it includes a character. */
    public boolean isSingleUnitBundle(Long productId) {
        return bundleComposition(productId).containsCharacter();
    }

    private BundleComposition bundleComposition(Long productId) {
        BundleComposition composition = productAvailabilityPort.findBundleComposition(productId);
        return composition != null ? composition : BundleComposition.EMPTY;
    }
}

package com.lumintra.backend.commerce.domain.service;

import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.model.BundleCheckoutInspection;
import com.lumintra.backend.commerce.domain.model.BundleComposition;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Domain port for checking hardware stock (LED_MODEL), bundle availability/stock (BUNDLE),
 * and digital ownership (OWNED_CHARACTER / CUSTOMER_SUBSCRIPTION).
 */
public interface ProductAvailabilityPort {

    boolean hasSufficientLedStock(Long productId, int requestedQuantity);

    boolean isDigitalProductOwned(Long customerId, Long productId, ProductType productType);

    AvailabilityCheckResult evaluateBundleAvailability(Long customerId, Long productId, int requestedQuantity);

    BundleCheckoutInspection inspectBundleForCheckout(Long customerId, Long productId, int requestedQuantity);

    /** Item kinds of the bundle sold as {@code productId}; {@link BundleComposition#EMPTY} when it is not a bundle. */
    BundleComposition findBundleComposition(Long productId);

    default Optional<Long> findCharacterVersionId(Long productId) {
        return Optional.empty();
    }

    default BigDecimal resolveEffectiveUnitPrice(Long customerId, ProductSnapshot product) {
        return product != null ? product.basePrice() : BigDecimal.ZERO;
    }
}

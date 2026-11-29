package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.model.BundleComposition;
import com.lumintra.backend.commerce.domain.model.CartItemLimits;
import com.lumintra.backend.commerce.domain.service.CartItemAvailabilityService;
import com.lumintra.backend.commerce.domain.service.ProductAvailabilityPort;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartItemAvailabilityServiceTest {

    @Mock private ProductAvailabilityPort productAvailabilityPort;

    private CartItemAvailabilityService service;

    @BeforeEach
    void setUp() {
        service = new CartItemAvailabilityService(productAvailabilityPort);
    }

    private static ProductSnapshot product(long id, ProductType type) {
        return new ProductSnapshot(id, "P" + id, type, null, new BigDecimal("100000.00"), ProductStatus.PUBLISHED);
    }

    @Test
    @DisplayName("UTCID01 [A]: a cart line of 7 bundles that include a character is unavailable with QUANTITY_LIMIT")
    void evaluate_bundleWithCharacterAboveOne_isQuantityLimited() {
        when(productAvailabilityPort.findBundleComposition(70L)).thenReturn(new BundleComposition(true, true));

        AvailabilityCheckResult result = service.evaluate(42L, product(70L, ProductType.BUNDLE), 7);

        assertThat(result.available()).isFalse();
        assertThat(result.unavailableReason()).isEqualTo(AvailabilityCheckResult.REASON_QUANTITY_LIMIT);
        verify(productAvailabilityPort, never()).evaluateBundleAvailability(any(), any(), anyInt());
    }

    @Test
    @DisplayName("UTCID02 [N]: limits are 1 for digital items and character bundles, stock-only for LED and LED bundles")
    void resolveLimits_perProductType() {
        when(productAvailabilityPort.findBundleComposition(70L)).thenReturn(new BundleComposition(true, false));
        when(productAvailabilityPort.findBundleComposition(71L)).thenReturn(new BundleComposition(false, true));

        Map<Long, CartItemLimits> limits = service.resolveLimits(Map.of(
                1L, product(1L, ProductType.CHARACTER),
                2L, product(2L, ProductType.SUBSCRIPTION),
                3L, product(3L, ProductType.LED),
                70L, product(70L, ProductType.BUNDLE),
                71L, product(71L, ProductType.BUNDLE)));

        assertThat(limits.get(1L)).isEqualTo(new CartItemLimits(1, false));
        assertThat(limits.get(2L)).isEqualTo(new CartItemLimits(1, false));
        assertThat(limits.get(3L)).isEqualTo(new CartItemLimits(null, true));
        assertThat(limits.get(70L)).isEqualTo(new CartItemLimits(1, false));
        assertThat(limits.get(71L)).isEqualTo(new CartItemLimits(null, true));
    }

    @Test
    @DisplayName("UTCID03 [B]: a missing product or unknown bundle composition falls back to no limit")
    void resolveLimits_missingData_fallsBack() {
        assertThat(service.resolveLimits((ProductSnapshot) null)).isEqualTo(CartItemLimits.UNLIMITED_DIGITAL);
        // Mockito returns null for the composition: treated as an empty bundle.
        assertThat(service.resolveLimits(product(72L, ProductType.BUNDLE))).isEqualTo(new CartItemLimits(null, false));
    }
}

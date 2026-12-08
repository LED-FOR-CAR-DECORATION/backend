package com.lumintra.backend.commerce;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.commerce.application.CustomerSubscriptionEntitlementService;
import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.infrastructure.integration.DefaultProductAvailabilityAdapter;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OwnedCharacterEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OwnedCharacterRepository;
import com.lumintra.backend.device.domain.service.LedStockLookupService;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
class DefaultProductAvailabilityAdapterTest {

    @Mock
    private LedStockLookupService ledStockLookupService;

    @Mock
    private CharacterLookupService characterLookupService;

    @Mock
    private BundleLookupService bundleLookupService;

    @Mock
    private OwnedCharacterRepository ownedCharacterRepository;

    @Mock
    private CustomerSubscriptionRepository customerSubscriptionRepository;

    @Mock
    private CustomerSubscriptionEntitlementService customerSubscriptionEntitlementService;

    private DefaultProductAvailabilityAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new DefaultProductAvailabilityAdapter(
                ledStockLookupService,
                characterLookupService,
                bundleLookupService,
                ownedCharacterRepository,
                customerSubscriptionRepository,
                customerSubscriptionEntitlementService
        );
    }

    @Test
    @DisplayName("hasSufficientLedStock checks stock >= requestedQuantity via LedStockLookupService")
    void hasSufficientLedStock_evaluatesBoundaryCorrectly() {
        when(ledStockLookupService.findStockByProductId(12L)).thenReturn(Optional.of(5L));

        assertThat(adapter.hasSufficientLedStock(12L, 5)).isTrue();
        assertThat(adapter.hasSufficientLedStock(12L, 6)).isFalse();
    }

    @Test
    @DisplayName("isDigitalProductOwned checks OWNED_CHARACTER and CUSTOMER_SUBSCRIPTION")
    void isDigitalProductOwned_checksCharacterAndSubscription() {
        when(characterLookupService.findVersionIdByProductId(30L)).thenReturn(Optional.of(300L));
        when(ownedCharacterRepository.existsByCustomerIdAndVersionIdAndIsRevokedFalse(42L, 300L)).thenReturn(true);
        when(customerSubscriptionEntitlementService.isSubscriptionProductAlreadyOwned(42L, 31L)).thenReturn(true);
        when(customerSubscriptionEntitlementService.isSubscriptionProductAlreadyOwned(42L, 32L)).thenReturn(false);

        assertThat(adapter.isDigitalProductOwned(42L, 30L, ProductType.CHARACTER)).isTrue();
        assertThat(adapter.isDigitalProductOwned(42L, 31L, ProductType.SUBSCRIPTION)).isTrue();
        assertThat(adapter.isDigitalProductOwned(42L, 32L, ProductType.SUBSCRIPTION)).isFalse();
    }

    @Test
    @DisplayName("evaluateBundleAvailability validates window, LED stock, and Complete-Your-Bundle character ownership")
    void evaluateBundleAvailability_validatesAllBundleRules() {
        Instant now = Instant.now();
        BundleSnapshot mixedBundle = new BundleSnapshot(
                9L, 70L, "Creator Pack", new BigDecimal("600000.00"), new BigDecimal("499000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.LED, 12L, null, 2, new BigDecimal("250000.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 300L, 1, new BigDecimal("100000.00"))
                )
        );

        when(bundleLookupService.findByProductId(70L)).thenReturn(Optional.of(mixedBundle));
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(300L)))
                .thenReturn(Set.of());
        when(ledStockLookupService.findStocksByModelIds(Set.of(12L))).thenReturn(Map.of(12L, 4L));

        // 2 bundles * 2 LED units = 4 required -> exact match available
        AvailabilityCheckResult ok = adapter.evaluateBundleAvailability(42L, 70L, 2);
        assertThat(ok.available()).isTrue();

        // 3 bundles * 2 LED units = 6 required -> out of stock
        AvailabilityCheckResult outOfStock = adapter.evaluateBundleAvailability(42L, 70L, 3);
        assertThat(outOfStock.available()).isFalse();
        assertThat(outOfStock.unavailableReason()).isEqualTo(AvailabilityCheckResult.REASON_OUT_OF_STOCK);

        // Owning the character in a mixed LED+Character bundle still allows buying the LED portion
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(300L)))
                .thenReturn(Set.of(300L));
        AvailabilityCheckResult mixedStillAvailable = adapter.evaluateBundleAvailability(42L, 70L, 1);
        assertThat(mixedStillAvailable.available()).isTrue();

        // Character-only bundle is blocked only when ALL characters are permanently owned
        BundleSnapshot charOnlyBundle = new BundleSnapshot(
                10L, 71L, "Quad Character Pack", new BigDecimal("400000.00"), new BigDecimal("280000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.CHARACTER, null, 301L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 302L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(3L, BundleItemType.CHARACTER, null, 303L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(4L, BundleItemType.CHARACTER, null, 304L, 1, new BigDecimal("100000.00"))
                )
        );
        when(bundleLookupService.findByProductId(71L)).thenReturn(Optional.of(charOnlyBundle));
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(301L, 302L, 303L, 304L)))
                .thenReturn(Set.of(301L, 302L, 303L));
        assertThat(adapter.evaluateBundleAvailability(42L, 71L, 1).available()).isTrue();

        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(301L, 302L, 303L, 304L)))
                .thenReturn(Set.of(301L, 302L, 303L, 304L));
        AvailabilityCheckResult allOwned = adapter.evaluateBundleAvailability(42L, 71L, 1);
        assertThat(allOwned.available()).isFalse();
        assertThat(allOwned.unavailableReason()).isEqualTo(AvailabilityCheckResult.REASON_ALREADY_OWNED);
    }

    @Test
    @DisplayName("Complete-Your-Bundle deducts permanently owned characters proportionally and rounds HALF_UP to whole VND")
    void resolveEffectiveUnitPrice_completeYourBundleProportionalPricing() {
        Instant now = Instant.now();
        // 4 characters @ 100k = 400k retail, bundlePrice = 280k (30% off)
        BundleSnapshot quadBundle = new BundleSnapshot(
                10L, 71L, "Quad Character Pack", new BigDecimal("400000.00"), new BigDecimal("280000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.CHARACTER, null, 301L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 302L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(3L, BundleItemType.CHARACTER, null, 303L, 1, new BigDecimal("100000.00")),
                        new BundleSnapshot.BundleItemSnapshot(4L, BundleItemType.CHARACTER, null, 304L, 1, new BigDecimal("100000.00"))
                )
        );
        ProductSnapshot quadProduct = new ProductSnapshot(
                71L, "Quad Character Pack", ProductType.BUNDLE, null, new BigDecimal("280000.00"), ProductStatus.PUBLISHED);
        when(bundleLookupService.findByProductId(71L)).thenReturn(Optional.of(quadBundle));

        // 0/4 owned -> exact bundlePrice
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(301L, 302L, 303L, 304L)))
                .thenReturn(Set.of());
        assertThat(adapter.resolveEffectiveUnitPrice(42L, quadProduct)).isEqualByComparingTo("280000.00");

        // 3/4 owned -> 100k * (280k / 400k) = 70,000.00
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(301L, 302L, 303L, 304L)))
                .thenReturn(Set.of(301L, 302L, 303L));
        assertThat(adapter.resolveEffectiveUnitPrice(42L, quadProduct)).isEqualByComparingTo("70000.00");

        // Mixed bundle: 1 LED 250k + 3 chars @ 30k = 340k retail, bundlePrice = 272k (20% off)
        BundleSnapshot mixedBundle = new BundleSnapshot(
                11L, 72L, "Starter Combo", new BigDecimal("340000.00"), new BigDecimal("272000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.LED, 12L, null, 1, new BigDecimal("250000.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 401L, 1, new BigDecimal("30000.00")),
                        new BundleSnapshot.BundleItemSnapshot(3L, BundleItemType.CHARACTER, null, 402L, 1, new BigDecimal("30000.00")),
                        new BundleSnapshot.BundleItemSnapshot(4L, BundleItemType.CHARACTER, null, 403L, 1, new BigDecimal("30000.00"))
                )
        );
        ProductSnapshot mixedProduct = new ProductSnapshot(
                72L, "Starter Combo", ProductType.BUNDLE, null, new BigDecimal("272000.00"), ProductStatus.PUBLISHED);
        when(bundleLookupService.findByProductId(72L)).thenReturn(Optional.of(mixedBundle));

        // 2/3 chars owned -> remaining 250k + 30k = 280k -> 280k * 0.8 = 224,000.00
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(401L, 402L, 403L)))
                .thenReturn(Set.of(401L, 402L));
        assertThat(adapter.resolveEffectiveUnitPrice(42L, mixedProduct)).isEqualByComparingTo("224000.00");

        // 3/3 chars owned -> remaining 1 LED 250k -> 250k * 0.8 = 200,000.00
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(401L, 402L, 403L)))
                .thenReturn(Set.of(401L, 402L, 403L));
        assertThat(adapter.resolveEffectiveUnitPrice(42L, mixedProduct)).isEqualByComparingTo("200000.00");

        // Odd VND rounding (HALF_UP to whole VND): 200,000 * 100,000 / 276,423 = 72,352.879... -> 72,353.00
        BundleSnapshot oddBundle = new BundleSnapshot(
                12L, 73L, "Odd Ratio Pack", new BigDecimal("276423.00"), new BigDecimal("200000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.CHARACTER, null, 501L, 1, new BigDecimal("176423.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 502L, 1, new BigDecimal("100000.00"))
                )
        );
        ProductSnapshot oddProduct = new ProductSnapshot(
                73L, "Odd Ratio Pack", ProductType.BUNDLE, null, new BigDecimal("200000.00"), ProductStatus.PUBLISHED);
        when(bundleLookupService.findByProductId(73L)).thenReturn(Optional.of(oddBundle));
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(501L, 502L)))
                .thenReturn(Set.of(501L));
        assertThat(adapter.resolveEffectiveUnitPrice(42L, oddProduct)).isEqualByComparingTo("72353.00");
    }

    @Test
    @DisplayName("All-Access subscription does NOT block or deduct price from bundles (only permanent ownership counts)")
    void allAccessSubscription_doesNotBlockOrDeductBundles() {
        when(characterLookupService.findVersionIdByProductId(30L)).thenReturn(Optional.of(300L));
        when(ownedCharacterRepository.existsByCustomerIdAndVersionIdAndIsRevokedFalse(42L, 300L)).thenReturn(false);
        when(customerSubscriptionEntitlementService.hasActiveAllAccessCharacters(42L)).thenReturn(true);

        // Standalone character still shows owned via all-access
        assertThat(adapter.isDigitalProductOwned(42L, 30L, ProductType.CHARACTER)).isTrue();

        Instant now = Instant.now();
        BundleSnapshot bundle = new BundleSnapshot(
                9L, 70L, "Creator Pack", new BigDecimal("600000.00"), new BigDecimal("499000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.CHARACTER, null, 300L, 1, new BigDecimal("600000.00")))
        );
        ProductSnapshot bundleProduct = new ProductSnapshot(
                70L, "Creator Pack", ProductType.BUNDLE, null, new BigDecimal("499000.00"), ProductStatus.PUBLISHED);
        when(bundleLookupService.findByProductId(70L)).thenReturn(Optional.of(bundle));
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(300L)))
                .thenReturn(Set.of());

        AvailabilityCheckResult bundleResult = adapter.evaluateBundleAvailability(42L, 70L, 1);
        assertThat(bundleResult.available()).isTrue();
        assertThat(adapter.resolveEffectiveUnitPrice(42L, bundleProduct)).isEqualByComparingTo("499000.00");
    }

    @Test
    @DisplayName("Complete-Your-Bundle deducts owned character even when customer owns a different version of the same character")
    void resolveEffectiveUnitPrice_deductsOwnedCharacterAcrossVersions() {
        Instant now = Instant.now();
        // Starter Combo: LED 190k + Pig v2 (25k) + Capybara v1 (30k) = 245k retail, bundlePrice = 209k
        BundleSnapshot starterBundle = new BundleSnapshot(
                20L, 80L, "Combo Khởi Đầu", new BigDecimal("245000.00"), new BigDecimal("209000.00"), "PUBLISHED",
                now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
                List.of(
                        new BundleSnapshot.BundleItemSnapshot(1L, BundleItemType.LED, 15L, null, 1, new BigDecimal("190000.00")),
                        new BundleSnapshot.BundleItemSnapshot(2L, BundleItemType.CHARACTER, null, 602L, 1, new BigDecimal("25000.00")),
                        new BundleSnapshot.BundleItemSnapshot(3L, BundleItemType.CHARACTER, null, 603L, 1, new BigDecimal("30000.00"))
                )
        );
        ProductSnapshot starterProduct = new ProductSnapshot(
                80L, "Combo Khởi Đầu", ProductType.BUNDLE, null, new BigDecimal("209000.00"), ProductStatus.PUBLISHED);
        when(bundleLookupService.findByProductId(80L)).thenReturn(Optional.of(starterBundle));
        // Customer owns Pig v1 (versionId=601) while bundle references Pig v2 (versionId=602)
        when(ownedCharacterRepository.findOwnedVersionIdsByCustomerIdAndVersionIdIn(42L, Set.of(602L, 603L)))
                .thenReturn(Set.of());
        when(ownedCharacterRepository.findByCustomerIdAndIsRevokedFalseOrderByGrantedAtDesc(42L))
                .thenReturn(List.of(OwnedCharacterEntity.create(42L, 601L, 900L)));
        when(characterLookupService.findDetailsByVersionIds(Set.of(601L, 602L, 603L)))
                .thenReturn(Map.of(
                        601L, new CharacterVersionSnapshot(601L, 1L, "Heo Hồng Cổ Điển", null, 1, null, 1, 0, 10L),
                        602L, new CharacterVersionSnapshot(602L, 1L, "Heo Hồng Cổ Điển", null, 2, null, 1, 0, 10L),
                        603L, new CharacterVersionSnapshot(603L, 2L, "Capybara Ôm Táo Đỏ", null, 1, null, 1, 0, 11L)
                ));

        // Remaining retail = 190k + 30k = 220k -> 209,000 * 220,000 / 245,000 = 187,673.47 -> 187,673.00
        assertThat(adapter.resolveEffectiveUnitPrice(42L, starterProduct)).isEqualByComparingTo("187673.00");
    }
}

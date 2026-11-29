package com.lumintra.backend.store;

import com.lumintra.backend.store.api.request.ProductFilterRequest;
import com.lumintra.backend.store.domain.model.ProductType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProductFilterRequestTest {

    @Test
    @DisplayName("UTCID01 [N]: Default filter generates stable cache key")
    void defaultFilter_generatesExpectedKey() {
        ProductFilterRequest request = new ProductFilterRequest();
        assertThat(request.toCacheKey()).isEqualTo("p=0:s=20:t=ALL:tag=ALL:min=0:max=INF");
    }

    @Test
    @DisplayName("UTCID02 [N]: Filter with parameters normalizes tag and formats prices")
    void filterWithParams_normalizesAndFormatsKey() {
        ProductFilterRequest request = new ProductFilterRequest(
                ProductType.LED,
                "  CyberPunk  ",
                new BigDecimal("100.50"),
                new BigDecimal("500.00"),
                1,
                10
        );

        assertThat(request.toCacheKey()).isEqualTo("p=1:s=10:t=LED:tag=cyberpunk:min=100.5:max=500");
    }

    @Test
    @DisplayName("UTCID03 [N]: Zero prices are formatted as 0")
    void zeroPrices_formattedAsZero() {
        ProductFilterRequest request = new ProductFilterRequest(
                null,
                null,
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                0,
                20
        );

        assertThat(request.toCacheKey()).isEqualTo("p=0:s=20:t=ALL:tag=ALL:min=0:max=0");
    }

    @Test
    @DisplayName("UTCID04 [N]: Identical filters produce exact same key")
    void identicalFilters_produceSameKey() {
        ProductFilterRequest req1 = new ProductFilterRequest(ProductType.CHARACTER, "Anime", new BigDecimal("50"), null, 0, 20);
        ProductFilterRequest req2 = new ProductFilterRequest(ProductType.CHARACTER, "anime", new BigDecimal("50.00"), null, 0, 20);

        assertThat(req1.toCacheKey()).isEqualTo(req2.toCacheKey());
    }

    @Test
    @DisplayName("PERF-09 UTCID05 [N]: tags are normalized and appended to the key; equivalent lists share a key")
    void tagsAndSort_areAppendedToKey() {
        ProductFilterRequest req1 = new ProductFilterRequest(null, null, List.of("Anime, cyberpunk", " ANIME "), null, null, null, "priceAsc", 0, 20);
        ProductFilterRequest req2 = new ProductFilterRequest(null, null, List.of("cyberpunk", "anime"), null, null, null, "priceAsc", 0, 20);

        assertThat(req1.tags()).containsExactly("anime", "cyberpunk");
        assertThat(req1.toCacheKey()).isEqualTo("p=0:s=20:t=ALL:tag=ALL:min=0:max=INF:tags=anime,cyberpunk:sort=priceAsc");
        assertThat(req1.toCacheKey()).isEqualTo(req2.toCacheKey());
    }

    @Test
    @DisplayName("PERF-09 UTCID06 [B]: blank tags/q/sort behave as omitted; free-text searches are not cacheable")
    void blankValues_areIgnored_andSearchIsNotCacheable() {
        ProductFilterRequest blank = new ProductFilterRequest(null, null, List.of(" ", ""), "  ", null, null, " ", 0, 20);
        assertThat(blank.tags()).isNull();
        assertThat(blank.q()).isNull();
        assertThat(blank.sort()).isNull();
        assertThat(blank.cacheable()).isTrue();
        assertThat(blank.toCacheKey()).isEqualTo("p=0:s=20:t=ALL:tag=ALL:min=0:max=INF");

        ProductFilterRequest search = new ProductFilterRequest(null, null, null, " samurai ", null, null, null, 0, 20);
        assertThat(search.q()).isEqualTo("samurai");
        assertThat(search.cacheable()).isFalse();
    }

    @Test
    @DisplayName("PERF-26 UTCID02 [N]: plan list keys are versioned because plan items now carry subscriptionDetails")
    void subscriptionKeyIsVersioned() {
        assertThat(new ProductFilterRequest(ProductType.SUBSCRIPTION, null).toCacheKey())
                .isEqualTo("p=0:s=20:t=SUBSCRIPTION:tag=ALL:min=0:max=INF:v=2");
    }
}

package com.lumintra.backend.store;

import com.lumintra.backend.shared.caching.CustomCacheErrorHandler;
import com.lumintra.backend.store.api.request.ProductFilterRequest;
import com.lumintra.backend.store.api.response.ProductFacetsResponse;
import com.lumintra.backend.store.api.response.ProductListResponse;
import com.lumintra.backend.store.application.GetProductFacetsUseCase;
import com.lumintra.backend.store.application.ListProductsUseCase;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheEvictor;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheNames;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductPriceRangeRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductTagCountRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductTypeCountRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** PERF-09: cache hit, miss, per-type keys, invalidation and outage for catalog facets and searches. */
@SpringJUnitConfig(classes = {
        GetProductFacetsUseCaseCachingTest.TestConfig.class,
        GetProductFacetsUseCase.class,
        ListProductsUseCase.class,
        StoreCacheEvictor.class
})
class GetProductFacetsUseCaseCachingTest {

    @Autowired private GetProductFacetsUseCase getProductFacetsUseCase;
    @Autowired private ListProductsUseCase listProductsUseCase;
    @Autowired private StoreCacheEvictor storeCacheEvictor;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductMapper productMapper;
    @Autowired private CacheManager cacheManager;
    @Autowired private AtomicBoolean outage;

    @BeforeEach
    void setUp() {
        reset(productRepository, productMapper);
        outage.set(false);
        for (String name : List.of(StoreCacheNames.PRODUCT_FACETS, StoreCacheNames.PRODUCTS)) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
        when(productRepository.countFacetTypes(ProductStatus.PUBLISHED))
                .thenReturn(List.of(new ProductTypeCountRow(ProductType.CHARACTER, 2L)));
        when(productRepository.countFacetTags(eq(ProductStatus.PUBLISHED), anyCollection()))
                .thenReturn(List.of(new ProductTagCountRow("Anime", 2L)));
        when(productRepository.findFacetPriceRange(eq(ProductStatus.PUBLISHED), anyCollection()))
                .thenReturn(new ProductPriceRangeRow(new BigDecimal("50000"), new BigDecimal("80000"), 2L));
    }

    @Test
    @DisplayName("PERF-09 CACHE01 [N]: miss queries the database, hit is served from store:product-facets")
    void missThenHit() {
        ProductFacetsResponse first = getProductFacetsUseCase.execute(ProductType.CHARACTER);
        ProductFacetsResponse second = getProductFacetsUseCase.execute(ProductType.CHARACTER);

        assertThat(second).isEqualTo(first);
        assertThat(first.total()).isEqualTo(2);
        verify(productRepository, times(1)).countFacetTypes(ProductStatus.PUBLISHED);
        assertThat(cacheManager.getCache(StoreCacheNames.PRODUCT_FACETS).get("CHARACTER")).isNotNull();
    }

    @Test
    @DisplayName("PERF-09 CACHE02 [N]: each product type (and ALL) has its own key")
    void separateKeysPerType() {
        getProductFacetsUseCase.execute(null);
        getProductFacetsUseCase.execute(ProductType.LED);

        verify(productRepository, times(2)).countFacetTypes(ProductStatus.PUBLISHED);
        assertThat(cacheManager.getCache(StoreCacheNames.PRODUCT_FACETS).get("ALL")).isNotNull();
        assertThat(cacheManager.getCache(StoreCacheNames.PRODUCT_FACETS).get("LED")).isNotNull();
    }

    @Test
    @DisplayName("PERF-09 CACHE03 [N]: product changes clear the facet cache so the next call is fresh")
    void evictionClearsFacets() {
        getProductFacetsUseCase.execute(ProductType.CHARACTER);
        storeCacheEvictor.evictAllProducts();
        getProductFacetsUseCase.execute(ProductType.CHARACTER);

        verify(productRepository, times(2)).countFacetTypes(ProductStatus.PUBLISHED);
    }

    @Test
    @DisplayName("PERF-09 CACHE04 [A]: cache outage degrades to the database")
    void outageFallsBackToDatabase() {
        outage.set(true);

        assertThat(getProductFacetsUseCase.execute(ProductType.CHARACTER).total()).isEqualTo(2);
        verify(productRepository, times(1)).countFacetTypes(ProductStatus.PUBLISHED);
    }

    @Test
    @DisplayName("PERF-09 CACHE05 [N]: free-text searches are never cached; tag/sort listings are")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void searchesAreNotCached() {
        when(productRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(productMapper.toProductListResponse(any(), any(), any(), any())).thenReturn(ProductListResponse.builder().items(List.of())
                .meta(new com.lumintra.backend.shared.response.PaginationMeta(0, 20, 0L, 0, false, false)).build());
        ProductFilterRequest search = new ProductFilterRequest(null, null, null, "samurai", null, null, null, 0, 20);
        ProductFilterRequest tagged = new ProductFilterRequest(null, null, List.of("anime"), null, null, null, "priceAsc", 0, 20);

        listProductsUseCase.execute(search);
        listProductsUseCase.execute(search);
        listProductsUseCase.execute(tagged);
        listProductsUseCase.execute(tagged);

        verify(productRepository, times(3)).findAll(any(Specification.class), any(Pageable.class));
        assertThat(cacheManager.getCache(StoreCacheNames.PRODUCTS).get(tagged.toCacheKey())).isNotNull();
    }

    @Configuration
    @EnableCaching
    static class TestConfig implements CachingConfigurer {

        @Bean
        ProductRepository productRepository() {
            return mock(ProductRepository.class);
        }


        @Bean
        SubscriptionDetailRepository subscriptionDetailRepository() {
            return mock(SubscriptionDetailRepository.class);
        }

        @Bean
        StoreRecommendationQueryRepository storeRecommendationQueryRepository() {
            return mock(StoreRecommendationQueryRepository.class);
        }

        @Bean
        ProductMapper productMapper() {
            return mock(ProductMapper.class);
        }

        @Bean
        AtomicBoolean outage() {
            return new AtomicBoolean(false);
        }

        @Bean
        CacheManager cacheManager(AtomicBoolean outage) {
            return new ConcurrentMapCacheManager() {
                @Override
                protected Cache createConcurrentMapCache(String name) {
                    return new ConcurrentMapCache(name) {
                        @Override
                        public ValueWrapper get(Object key) {
                            if (outage.get()) {
                                throw new IllegalStateException("Simulated cache outage");
                            }
                            return super.get(key);
                        }

                        @Override
                        public void put(Object key, Object value) {
                            if (outage.get()) {
                                throw new IllegalStateException("Simulated cache outage");
                            }
                            super.put(key, value);
                        }
                    };
                }
            };
        }

        @Override
        public CacheErrorHandler errorHandler() {
            return new CustomCacheErrorHandler();
        }
    }
}

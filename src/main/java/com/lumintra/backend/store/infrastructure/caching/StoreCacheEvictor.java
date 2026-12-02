package com.lumintra.backend.store.infrastructure.caching;

import com.lumintra.backend.dashboard.infrastructure.caching.DashboardCacheNames;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StoreCacheEvictor {

    private static final Logger log = LoggerFactory.getLogger(StoreCacheEvictor.class);

    private final CacheManager cacheManager;

    /**
     * Evicts all product list cache entries when products or categories are modified/created/deleted.
     */
    public void evictAllProducts() {
        try {
            Cache cache = cacheManager.getCache(StoreCacheNames.PRODUCTS);
            if (cache != null) {
                cache.clear();
                log.info("Product list caches evicted [namespace={}]", StoreCacheNames.PRODUCTS);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict product list cache [namespace={}] [error={}]",
                    StoreCacheNames.PRODUCTS, ex.getMessage());
        }
        try {
            Cache facetsCache = cacheManager.getCache(StoreCacheNames.PRODUCT_FACETS);
            if (facetsCache != null) {
                facetsCache.clear();
                log.info("Product facet caches evicted [namespace={}]", StoreCacheNames.PRODUCT_FACETS);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict product facet cache [namespace={}] [error={}]",
                    StoreCacheNames.PRODUCT_FACETS, ex.getMessage());
        }
        try {
            Cache recommendationsCache = cacheManager.getCache(StoreCacheNames.RECOMMENDATIONS);
            if (recommendationsCache != null) {
                recommendationsCache.clear();
                log.info("Store recommendation caches evicted [namespace={}]", StoreCacheNames.RECOMMENDATIONS);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict store recommendation cache [namespace={}] [error={}]",
                    StoreCacheNames.RECOMMENDATIONS, ex.getMessage());
        }
        try {
            Cache dashboardCache = cacheManager.getCache(DashboardCacheNames.MANAGER_KPI);
            if (dashboardCache != null) {
                dashboardCache.clear();
                log.info("Dashboard KPI cache evicted [namespace={}]", DashboardCacheNames.MANAGER_KPI);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict dashboard KPI cache [namespace={}] [error={}]",
                    DashboardCacheNames.MANAGER_KPI, ex.getMessage());
        }
    }

    /**
     * Evicts all single-product detail caches (including LEDs and bundles containing them)
     * as well as all product list, facet, recommendation, and KPI caches.
     */
    public void evictAllProductDetailsAndLists() {
        try {
            Cache productCache = cacheManager.getCache(StoreCacheNames.PRODUCT);
            if (productCache != null) {
                productCache.clear();
                log.info("All product detail caches evicted [namespace={}]", StoreCacheNames.PRODUCT);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict all product detail caches [namespace={}] [error={}]",
                    StoreCacheNames.PRODUCT, ex.getMessage());
        }
        evictAllProducts();
    }

    /**
     * Evicts single product detail cache and all product list caches.
     *
     * @param productId ID of the updated or removed product
     */
    public void evictProductAndAllProducts(Long productId) {
        try {
            Cache productCache = cacheManager.getCache(StoreCacheNames.PRODUCT);
            if (productCache != null && productId != null) {
                productCache.evict(productId);
                log.info("Product cache evicted [productId={}]", productId);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict product cache [productId={}] [error={}]",
                    productId, ex.getMessage());
        }
        evictAllProducts();
    }
}

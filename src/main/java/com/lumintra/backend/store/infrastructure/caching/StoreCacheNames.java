package com.lumintra.backend.store.infrastructure.caching;

public final class StoreCacheNames {

    private StoreCacheNames() {
        // Prevent instantiation
    }

    /**
     * Cache namespace for store product list queries with filter parameters.
     * Full Redis Key format: store:products:{queryKey}
     * TTL: 15 minutes
     */
    public static final String PRODUCTS = "store:products";

    /**
     * Cache namespace for single product details.
     * Full Redis Key format: store:product:{id}
     * TTL: 30 minutes
     */
    public static final String PRODUCT = "store:product";

    /**
     * Cache namespace for store category tags.
     * Full Redis Key format: store:tags:{key}
     * TTL: 60 minutes
     */
    public static final String TAGS = "store:tags";

    /**
     * PERF-09: cache namespace for catalog facets (counts per type/tag, price range).
     * Full Redis Key format: store:product-facets:{productType|ALL}
     * TTL: 15 minutes, cleared with the product list caches.
     */
    public static final String PRODUCT_FACETS = "store:product-facets";

    /**
     * Cache namespace for storefront best-sellers and newly stocked LED arrivals.
     * Full Redis Key format: store:recommendations:{key}
     * TTL: 10 minutes, cleared when products change.
     */
    public static final String RECOMMENDATIONS = "store:recommendations";
}

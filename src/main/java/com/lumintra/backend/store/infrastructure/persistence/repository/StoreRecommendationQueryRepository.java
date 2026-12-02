package com.lumintra.backend.store.infrastructure.persistence.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class StoreRecommendationQueryRepository {

    private final EntityManager entityManager;

    @SuppressWarnings("unchecked")
    public List<ProductSalesRow> findBestSellingPublishedProducts(int limit) {
        String sql = """
                SELECT p.product_id,
                       COALESCE(SUM(CASE WHEN o.order_id IS NOT NULL THEN oi.quantity ELSE 0 END), 0) AS sold_qty
                FROM product p
                LEFT JOIN order_item oi ON oi.product_id = p.product_id
                LEFT JOIN "order" o ON o.order_id = oi.order_id
                  AND o.status NOT IN ('PENDING_PAYMENT', 'DELIVERY_FAILED', 'REFUNDED', 'CANCELED')
                WHERE p.status = 'PUBLISHED'
                GROUP BY p.product_id, p.created_at
                ORDER BY sold_qty DESC, p.created_at DESC, p.product_id DESC
                """;
        Query query = entityManager.createNativeQuery(sql);
        query.setMaxResults(Math.max(1, limit));
        List<Object[]> rows = query.getResultList();
        List<ProductSalesRow> result = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            if (row[0] == null) {
                continue;
            }
            result.add(new ProductSalesRow(toLong(row[0]), toLong(row[1])));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public Map<Long, Long> findAllPublishedSalesCounts() {
        String sql = """
                SELECT p.product_id,
                       COALESCE(SUM(CASE WHEN o.order_id IS NOT NULL THEN oi.quantity ELSE 0 END), 0) AS sold_qty
                FROM product p
                LEFT JOIN order_item oi ON oi.product_id = p.product_id
                LEFT JOIN "order" o ON o.order_id = oi.order_id
                  AND o.status NOT IN ('PENDING_PAYMENT', 'DELIVERY_FAILED', 'REFUNDED', 'CANCELED')
                WHERE p.status = 'PUBLISHED'
                GROUP BY p.product_id
                """;
        List<Object[]> rows = entityManager.createNativeQuery(sql).getResultList();
        Map<Long, Long> counts = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row[0] != null) {
                counts.put(toLong(row[0]), toLong(row[1]));
            }
        }
        return counts;
    }

    @SuppressWarnings("unchecked")
    public List<NewLedArrivalRow> findNewLedArrivals(int limit) {
        String sql = """
                SELECT p.product_id,
                       lm.model_id,
                       lm.model_name,
                       lm.stock_quantity,
                       COALESCE(MAX(li.created_at), lm.created_at, p.created_at) AS latest_stocked_at
                FROM product p
                INNER JOIN led_model lm ON lm.product_id = p.product_id
                LEFT JOIN led_instance li ON li.model_id = lm.model_id AND li.status = 'IN_STOCK'
                WHERE p.status = 'PUBLISHED'
                  AND p.product_type = 'LED'
                  AND lm.status <> 'DEPRECATED'
                GROUP BY p.product_id, lm.model_id, lm.model_name, lm.stock_quantity, lm.created_at, p.created_at
                ORDER BY CASE WHEN lm.stock_quantity > 0 THEN 0 ELSE 1 END ASC,
                         latest_stocked_at DESC,
                         p.created_at DESC,
                         p.product_id DESC
                """;
        Query query = entityManager.createNativeQuery(sql);
        query.setMaxResults(Math.max(1, limit));
        List<Object[]> rows = query.getResultList();
        List<NewLedArrivalRow> result = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            if (row[0] == null || row[1] == null) {
                continue;
            }
            result.add(new NewLedArrivalRow(
                    toLong(row[0]),
                    toLong(row[1]),
                    row[2] != null ? row[2].toString() : null,
                    toLong(row[3]),
                    toInstant(row[4])
            ));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public Map<Long, Long> findCoPurchasedProductCounts(Collection<Long> seedProductIds) {
        if (seedProductIds == null || seedProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String sql = """
                SELECT oi2.product_id, COUNT(DISTINCT oi2.order_id) AS pair_count
                FROM order_item oi1
                INNER JOIN "order" o ON o.order_id = oi1.order_id
                  AND o.status NOT IN ('PENDING_PAYMENT', 'DELIVERY_FAILED', 'REFUNDED', 'CANCELED')
                INNER JOIN order_item oi2 ON oi2.order_id = oi1.order_id
                WHERE oi1.product_id IN (:seedIds)
                  AND oi2.product_id NOT IN (:seedIds)
                GROUP BY oi2.product_id
                """;
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("seedIds", seedProductIds);
        List<Object[]> rows = query.getResultList();
        Map<Long, Long> result = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row[0] != null) {
                result.put(toLong(row[0]), toLong(row[1]));
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public Map<Long, Long> findPublishedLedStockByProductId() {
        String sql = """
                SELECT lm.product_id, lm.stock_quantity
                FROM led_model lm
                INNER JOIN product p ON p.product_id = lm.product_id
                WHERE p.status = 'PUBLISHED'
                  AND p.product_type = 'LED'
                  AND lm.product_id IS NOT NULL
                """;
        List<Object[]> rows = entityManager.createNativeQuery(sql).getResultList();
        Map<Long, Long> stocks = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row[0] != null) {
                stocks.put(toLong(row[0]), Math.max(0L, toLong(row[1])));
            }
        }
        return stocks;
    }

    /**
     * Computes maximum purchasable units for every published BUNDLE containing at least one LED item,
     * as min(floor(led_model.stock_quantity / required_qty_per_bundle)) across all LED models in the bundle.
     * Digital-only bundles (without LED items) are omitted from the returned map.
     */
    @SuppressWarnings("unchecked")
    public Map<Long, Long> findPublishedBundleStockByProductId() {
        String sql = """
                SELECT b.product_id, bi.model_id, bi.quantity, COALESCE(lm.stock_quantity, 0)
                FROM bundle b
                INNER JOIN product p ON p.product_id = b.product_id
                INNER JOIN bundle_item bi ON bi.bundle_id = b.bundle_id AND bi.item_type = 'LED'
                LEFT JOIN led_model lm ON lm.model_id = bi.model_id
                WHERE p.status = 'PUBLISHED'
                  AND p.product_type = 'BUNDLE'
                  AND b.product_id IS NOT NULL
                """;
        List<Object[]> rows = entityManager.createNativeQuery(sql).getResultList();
        if (rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Map<Long, Long>> requiredByBundleAndModel = new HashMap<>();
        Map<Long, Long> stockByModelId = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] == null) {
                continue;
            }
            Long bundleProductId = toLong(row[0]);
            Long modelId = row[1] != null ? toLong(row[1]) : -1L;
            long qty = Math.max(1L, toLong(row[2]));
            long modelStock = Math.max(0L, toLong(row[3]));

            requiredByBundleAndModel
                    .computeIfAbsent(bundleProductId, ignored -> new HashMap<>())
                    .merge(modelId, qty, Long::sum);
            stockByModelId.put(modelId, modelStock);
        }

        Map<Long, Long> result = new HashMap<>(requiredByBundleAndModel.size());
        for (Map.Entry<Long, Map<Long, Long>> entry : requiredByBundleAndModel.entrySet()) {
            long minBundles = Long.MAX_VALUE;
            for (Map.Entry<Long, Long> req : entry.getValue().entrySet()) {
                long available = req.getKey() < 0 ? 0L : stockByModelId.getOrDefault(req.getKey(), 0L);
                minBundles = Math.min(minBundles, available / Math.max(1L, req.getValue()));
            }
            result.put(entry.getKey(), minBundles == Long.MAX_VALUE ? 0L : minBundles);
        }
        return result;
    }

    /**
     * Combined available hardware stock map for all published LED products and LED-containing bundles.
     */
    public Map<Long, Long> findPublishedHardwareStockByProductId() {
        Map<Long, Long> ledStocks = findPublishedLedStockByProductId();
        Map<Long, Long> bundleStocks = findPublishedBundleStockByProductId();
        if (ledStocks.isEmpty() && bundleStocks.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Long> combined = new HashMap<>(ledStocks.size() + bundleStocks.size());
        combined.putAll(ledStocks);
        combined.putAll(bundleStocks);
        return combined;
    }

    @SuppressWarnings("unchecked")
    public Map<Long, BundleComposition> findAllBundleCompositionByProductId() {
        String sql = """
                SELECT b.product_id, bi.item_type, bi.version_id, cv.product_id AS char_product_id
                FROM bundle b
                INNER JOIN bundle_item bi ON bi.bundle_id = b.bundle_id
                LEFT JOIN character_version cv ON cv.version_id = bi.version_id
                WHERE b.product_id IS NOT NULL
                """;
        List<Object[]> rows = entityManager.createNativeQuery(sql).getResultList();
        Map<Long, MutableBundleComposition> acc = new LinkedHashMap<>();
        for (Object[] row : rows) {
            if (row[0] == null) {
                continue;
            }
            Long bundleProductId = toLong(row[0]);
            String itemType = row[1] != null ? row[1].toString() : "";
            MutableBundleComposition comp = acc.computeIfAbsent(bundleProductId, ignored -> new MutableBundleComposition());
            if ("LED".equalsIgnoreCase(itemType)) {
                comp.containsLed = true;
            } else if ("CHARACTER".equalsIgnoreCase(itemType)) {
                comp.containsCharacter = true;
                if (row[2] != null) {
                    comp.characterVersionIds.add(toLong(row[2]));
                }
                if (row[3] != null) {
                    comp.characterProductIds.add(toLong(row[3]));
                }
            }
        }
        Map<Long, BundleComposition> result = new HashMap<>(acc.size());
        for (Map.Entry<Long, MutableBundleComposition> entry : acc.entrySet()) {
            MutableBundleComposition c = entry.getValue();
            result.put(entry.getKey(), new BundleComposition(
                    c.containsLed,
                    c.containsCharacter,
                    Set.copyOf(c.characterVersionIds),
                    Set.copyOf(c.characterProductIds)
            ));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public CustomerRecommendationProfile loadCustomerRecommendationProfile(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("customerId must not be null");
        }

        // 1. Owned character version IDs & linked store product IDs
        Set<Long> ownedVersionIds = new HashSet<>();
        Set<Long> ownedCharacterProductIds = new HashSet<>();
        String ownedCharsSql = """
                SELECT oc.version_id, cv.product_id
                FROM owned_character oc
                LEFT JOIN character_version cv ON cv.version_id = oc.version_id
                WHERE oc.customer_id = :customerId
                  AND oc.is_revoked = FALSE
                """;
        List<Object[]> ownedRows = entityManager.createNativeQuery(ownedCharsSql)
                .setParameter("customerId", customerId)
                .getResultList();
        for (Object[] row : ownedRows) {
            if (row[0] != null) {
                ownedVersionIds.add(toLong(row[0]));
            }
            if (row[1] != null) {
                ownedCharacterProductIds.add(toLong(row[1]));
            }
        }

        // 2. Active subscriptions & all-access character entitlement
        Set<Long> activeSubscriptionProductIds = new HashSet<>();
        boolean hasAllAccessCharacters = false;
        String subsSql = """
                SELECT cs.product_id, COALESCE(sd.all_access_characters, FALSE)
                FROM customer_subscription cs
                LEFT JOIN subscription_detail sd ON sd.product_id = cs.product_id
                WHERE cs.customer_id = :customerId
                  AND cs.status = 'ACTIVE'
                """;
        List<Object[]> subRows = entityManager.createNativeQuery(subsSql)
                .setParameter("customerId", customerId)
                .getResultList();
        for (Object[] row : subRows) {
            if (row[0] != null) {
                activeSubscriptionProductIds.add(toLong(row[0]));
            }
            if (Boolean.TRUE.equals(row[1])) {
                hasAllAccessCharacters = true;
            }
        }

        // 3. Bound physical LED devices
        String boundLedSql = """
                SELECT COUNT(li.instance_id)
                FROM led_instance li
                WHERE li.owner_customer_id = :customerId
                """;
        long boundLedCount = toLong(entityManager.createNativeQuery(boundLedSql)
                .setParameter("customerId", customerId)
                .getSingleResult());

        // 4. Past valid purchased products (for history tags & LED ownership detection)
        Set<Long> purchasedProductIds = new HashSet<>();
        boolean hasOrderedLed = false;
        String purchasedSql = """
                SELECT DISTINCT oi.product_id, p.product_type
                FROM "order" o
                INNER JOIN order_item oi ON oi.order_id = o.order_id
                INNER JOIN product p ON p.product_id = oi.product_id
                WHERE o.customer_id = :customerId
                  AND o.status NOT IN ('PENDING_PAYMENT', 'DELIVERY_FAILED', 'REFUNDED', 'CANCELED')
                """;
        List<Object[]> purchasedRows = entityManager.createNativeQuery(purchasedSql)
                .setParameter("customerId", customerId)
                .getResultList();
        for (Object[] row : purchasedRows) {
            if (row[0] != null) {
                purchasedProductIds.add(toLong(row[0]));
            }
            if (row[1] != null && "LED".equalsIgnoreCase(row[1].toString())) {
                hasOrderedLed = true;
            }
        }

        // 5. Persisted cart product IDs
        Set<Long> dbCartProductIds = new HashSet<>();
        String cartSql = """
                SELECT ci.product_id
                FROM cart c
                INNER JOIN cart_item ci ON ci.cart_id = c.cart_id
                WHERE c.customer_id = :customerId
                """;
        List<Object> cartRows = entityManager.createNativeQuery(cartSql)
                .setParameter("customerId", customerId)
                .getResultList();
        for (Object row : cartRows) {
            if (row != null) {
                dbCartProductIds.add(toLong(row));
            }
        }

        return new CustomerRecommendationProfile(
                customerId,
                Set.copyOf(ownedVersionIds),
                Set.copyOf(ownedCharacterProductIds),
                Set.copyOf(activeSubscriptionProductIds),
                hasAllAccessCharacters,
                boundLedCount > 0 || hasOrderedLed,
                Set.copyOf(purchasedProductIds),
                Set.copyOf(dbCartProductIds)
        );
    }

    private static long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }

    private static Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant();
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        return Instant.parse(value.toString());
    }

    public record ProductSalesRow(Long productId, long soldCount) {}

    public record NewLedArrivalRow(
            Long productId,
            Long modelId,
            String modelName,
            long stockQuantity,
            Instant latestStockedAt
    ) {}

    public record BundleComposition(
            boolean containsLed,
            boolean containsCharacter,
            Set<Long> characterVersionIds,
            Set<Long> characterProductIds
    ) {}

    public record CustomerRecommendationProfile(
            Long customerId,
            Set<Long> ownedCharacterVersionIds,
            Set<Long> ownedCharacterProductIds,
            Set<Long> activeSubscriptionProductIds,
            boolean hasAllAccessCharacters,
            boolean hasOwnedLedDevice,
            Set<Long> purchasedProductIds,
            Set<Long> dbCartProductIds
    ) {}

    private static final class MutableBundleComposition {
        boolean containsLed;
        boolean containsCharacter;
        final Set<Long> characterVersionIds = new HashSet<>();
        final Set<Long> characterProductIds = new HashSet<>();
    }
}

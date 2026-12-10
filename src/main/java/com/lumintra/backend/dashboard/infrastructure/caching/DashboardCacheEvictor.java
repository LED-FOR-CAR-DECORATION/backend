package com.lumintra.backend.dashboard.infrastructure.caching;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Clears the cached manager KPI overview when data it summarizes changes outside the store module
 * (for example warranty tickets). Eviction runs after the surrounding transaction commits, so a
 * dashboard request racing the write can't put the old values back into the cache.
 */
@Component
public class DashboardCacheEvictor {

    private static final Logger log = LoggerFactory.getLogger(DashboardCacheEvictor.class);

    private final ObjectProvider<CacheManager> cacheManager;

    public DashboardCacheEvictor(ObjectProvider<CacheManager> cacheManager) {
        this.cacheManager = cacheManager;
    }

    /** Evicts after commit when a transaction is active, otherwise immediately. A rollback keeps the cache. */
    public void evictManagerKpiAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictManagerKpi();
                }
            });
            return;
        }
        evictManagerKpi();
    }

    void evictManagerKpi() {
        CacheManager manager = cacheManager.getIfAvailable();
        if (manager == null) {
            return;
        }
        try {
            Cache cache = manager.getCache(DashboardCacheNames.MANAGER_KPI);
            if (cache != null) {
                cache.clear();
                log.info("Dashboard KPI cache evicted [namespace={}]", DashboardCacheNames.MANAGER_KPI);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict dashboard KPI cache [namespace={}] [error={}]",
                    DashboardCacheNames.MANAGER_KPI, ex.getMessage());
        }
    }
}

package com.lumintra.backend.dashboard.infrastructure.caching;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardCacheEvictorTest {

    private final CacheManager cacheManager = mock(CacheManager.class);
    private final Cache cache = mock(Cache.class);

    @SuppressWarnings("unchecked")
    private DashboardCacheEvictor evictor(CacheManager manager) {
        ObjectProvider<CacheManager> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(manager);
        return new DashboardCacheEvictor(provider);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void evictsImmediatelyWithoutTransaction() {
        when(cacheManager.getCache(DashboardCacheNames.MANAGER_KPI)).thenReturn(cache);

        evictor(cacheManager).evictManagerKpiAfterCommit();

        verify(cache).clear();
    }

    @Test
    void evictsOnlyAfterCommitInsideTransaction() {
        when(cacheManager.getCache(DashboardCacheNames.MANAGER_KPI)).thenReturn(cache);
        TransactionSynchronizationManager.initSynchronization();

        evictor(cacheManager).evictManagerKpiAfterCommit();
        verify(cache, never()).clear();

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(cache).clear();
    }

    @Test
    void ignoresMissingCacheManagerAndCacheErrors() {
        evictor(null).evictManagerKpiAfterCommit();

        when(cacheManager.getCache(DashboardCacheNames.MANAGER_KPI)).thenReturn(cache);
        doThrow(new IllegalStateException("redis down")).when(cache).clear();
        evictor(cacheManager).evictManagerKpiAfterCommit();
    }
}

package com.lumintra.backend.store.infrastructure.caching;

import com.lumintra.backend.device.domain.event.LedStockChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class StoreStockChangedCacheListener {

    private final StoreCacheEvictor evictor;

    @TransactionalEventListener
    public void afterCommit(LedStockChangedEvent event) {
        evictor.evictAllProductDetailsAndLists();
    }
}

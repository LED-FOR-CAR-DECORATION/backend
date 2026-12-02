package com.lumintra.backend.device.domain.event;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;

/**
 * Published whenever one or more LED hardware models have their stock_quantity mutated
 * (checkout deduction, order cancellation restoration, stock-in, or admin inventory update).
 */
public record LedStockChangedEvent(Set<Long> modelIds) {

    public LedStockChangedEvent {
        modelIds = modelIds != null ? Set.copyOf(modelIds) : Collections.emptySet();
    }

    public static LedStockChangedEvent of(Collection<Long> modelIds) {
        return new LedStockChangedEvent(modelIds != null ? Set.copyOf(modelIds) : Collections.emptySet());
    }
}

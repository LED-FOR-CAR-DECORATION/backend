package com.lumintra.backend.device.infrastructure.persistence;

import com.lumintra.backend.device.domain.event.LedStockChangedEvent;
import com.lumintra.backend.device.domain.service.LedInventoryService;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Service
public class LedInventoryServiceImpl implements LedInventoryService {

    private static final Logger log = LoggerFactory.getLogger(LedInventoryServiceImpl.class);

    private final LedModelRepository ledModelRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public LedInventoryServiceImpl(
            LedModelRepository ledModelRepository,
            ApplicationEventPublisher eventPublisher) {
        this.ledModelRepository = ledModelRepository;
        this.eventPublisher = eventPublisher;
    }

    public LedInventoryServiceImpl(LedModelRepository ledModelRepository) {
        this(ledModelRepository, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findModelIdByLedProductId(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return ledModelRepository.findByProductId(productId).map(LedModelEntity::getModelId);
    }

    @Override
    @Transactional
    public boolean deductStocksIfAvailable(Map<Long, Long> requiredQuantitiesByModelId) {
        if (requiredQuantitiesByModelId == null || requiredQuantitiesByModelId.isEmpty()) {
            return true;
        }

        // Sort model IDs ascending to guarantee deterministic row-lock ordering across concurrent transactions
        Map<Long, Long> orderedQuantities = new TreeMap<>(requiredQuantitiesByModelId);
        for (Map.Entry<Long, Long> entry : orderedQuantities.entrySet()) {
            Long modelId = entry.getKey();
            Long quantity = entry.getValue();
            if (modelId == null || quantity == null || quantity <= 0) {
                return false;
            }
            int updatedRows = ledModelRepository.deductStockIfAvailable(modelId, quantity);
            if (updatedRows == 0) {
                return false;
            }
        }
        if (eventPublisher != null) {
            eventPublisher.publishEvent(LedStockChangedEvent.of(orderedQuantities.keySet()));
        }
        return true;
    }

    @Override
    @Transactional
    public void restoreStocks(Map<Long, Long> quantitiesByModelId) {
        if (quantitiesByModelId == null || quantitiesByModelId.isEmpty()) {
            return;
        }

        // Guard against null keys before sorting ascending to preserve deterministic row-lock ordering
        Map<Long, Long> orderedQuantities = new TreeMap<>();
        for (Map.Entry<Long, Long> entry : quantitiesByModelId.entrySet()) {
            Long modelId = entry.getKey();
            Long quantity = entry.getValue();
            if (modelId != null && quantity != null && quantity > 0) {
                orderedQuantities.merge(modelId, quantity, Long::sum);
            }
        }

        boolean anyRestored = false;
        for (Map.Entry<Long, Long> entry : orderedQuantities.entrySet()) {
            int updatedRows = ledModelRepository.restoreStock(entry.getKey(), entry.getValue());
            if (updatedRows == 0) {
                log.warn("Skipped LED stock restoration because hardware model no longer exists [modelId={}] [quantity={}]",
                        entry.getKey(), entry.getValue());
            } else {
                anyRestored = true;
            }
        }
        if (anyRestored && eventPublisher != null) {
            eventPublisher.publishEvent(LedStockChangedEvent.of(orderedQuantities.keySet()));
        }
    }
}

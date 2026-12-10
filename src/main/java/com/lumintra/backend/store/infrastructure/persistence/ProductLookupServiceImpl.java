package com.lumintra.backend.store.infrastructure.persistence;

import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductLookupServiceImpl implements ProductLookupService {

    private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<ProductSnapshot> findSnapshotById(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return productRepository.findById(productId).map(this::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductSnapshot> findSnapshotsByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        return productRepository.findAllById(productIds).stream()
                .map(this::toSnapshot)
                .collect(Collectors.toMap(
                        ProductSnapshot::productId,
                        Function.identity(),
                        (existing, replacement) -> existing
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductSnapshot> findAllSnapshots() {
        return productRepository.findAll().stream()
                .map(this::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductSnapshot> findPublishedByType(ProductType productType) {
        if (productType == null) {
            return Collections.emptyList();
        }
        return productRepository.findAllByProductTypeAndStatusOrderByProductIdDesc(productType, ProductStatus.PUBLISHED)
                .stream()
                .map(this::toSnapshot)
                .toList();
    }

    private ProductSnapshot toSnapshot(ProductEntity entity) {
        return new ProductSnapshot(
                entity.getProductId(),
                entity.getProductName(),
                entity.getProductType(),
                entity.getThumbnailUrl(),
                entity.getBasePrice(),
                entity.getStatus(),
                entity.getRejectionReason()
        );
    }
}

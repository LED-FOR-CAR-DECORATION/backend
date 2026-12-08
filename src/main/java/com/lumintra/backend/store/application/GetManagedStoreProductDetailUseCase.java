package com.lumintra.backend.store.application;

import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.shared.exception.store.ProductNotFoundException;
import com.lumintra.backend.store.api.response.ManagedStoreProductResponse;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * PERF-15: one managed product in any lifecycle status (the public detail hides UNPUBLISHED/DELETED, so editors
 * used to page through the whole managed list to find one product). Not cached: editors must see their own writes.
 */
@Service
@RequiredArgsConstructor
public class GetManagedStoreProductDetailUseCase {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CharacterLookupService characterLookupService;
    private final EmployeeLookupService employeeLookupService;

    @Transactional(readOnly = true)
    public ManagedStoreProductResponse.Item execute(Long productId) {
        return productRepository.findWithTagsByProductId(productId)
                .map(entity -> {
                    var infoMap = ListManagedStoreProductsUseCase.loadCharacterReviewInfo(
                            List.of(entity), characterLookupService, employeeLookupService);
                    return ListManagedStoreProductsUseCase.toItem(
                            entity, productMapper, infoMap.get(entity.getProductId()));
                })
                .orElseThrow(() -> new ProductNotFoundException("Product not found."));
    }
}

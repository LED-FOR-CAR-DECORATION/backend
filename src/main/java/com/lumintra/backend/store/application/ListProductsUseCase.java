package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.request.ProductFilterRequest;
import com.lumintra.backend.store.api.response.ProductListResponse;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheNames;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductSpecifications;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ListProductsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ListProductsUseCase.class);

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final SubscriptionDetailRepository subscriptionDetailRepository;
    private final StoreRecommendationQueryRepository recommendationQueryRepository;

    @Autowired
    public ListProductsUseCase(
            ProductRepository productRepository,
            ProductMapper productMapper,
            SubscriptionDetailRepository subscriptionDetailRepository,
            StoreRecommendationQueryRepository recommendationQueryRepository) {
        this.productRepository = productRepository;
        this.productMapper = productMapper;
        this.subscriptionDetailRepository = subscriptionDetailRepository;
        this.recommendationQueryRepository = recommendationQueryRepository;
    }

    public ListProductsUseCase(
            ProductRepository productRepository,
            ProductMapper productMapper,
            SubscriptionDetailRepository subscriptionDetailRepository) {
        this(productRepository, productMapper, subscriptionDetailRepository, null);
    }

    @Cacheable(value = StoreCacheNames.PRODUCTS, key = "#request.toCacheKey()", condition = "#request.cacheable()", unless = "#result == null")
    @Transactional(readOnly = true)
    public ProductListResponse execute(ProductFilterRequest request) {
        Pageable pageable = PageRequest.of(request.page(), request.size(), ProductSpecifications.toSort(request.sort()));

        Page<ProductEntity> productPage = productRepository.findAll(
                ProductSpecifications.withFilter(request),
                pageable
        );

        Map<Long, Long> soldCounts = (!productPage.isEmpty() && recommendationQueryRepository != null)
                ? recommendationQueryRepository.findAllPublishedSalesCounts()
                : Collections.emptyMap();

        Map<Long, Long> stockQuantities = (!productPage.isEmpty() && recommendationQueryRepository != null)
                ? recommendationQueryRepository.findPublishedHardwareStockByProductId()
                : Collections.emptyMap();

        ProductListResponse response = productMapper.toProductListResponse(
                productPage,
                loadSubscriptionDetails(productPage.getContent()),
                soldCounts,
                stockQuantities
        );

        log.info("Catalog browsing completed [page={}] [size={}] [totalElements={}]",
                response.meta().getPage(), response.meta().getSize(), response.meta().getTotalElements());

        return response;
    }

    /** One query for the benefits of every plan on the page (the plan list used to call the detail API per plan). */
    private Map<Long, SubscriptionDetailEntity> loadSubscriptionDetails(List<ProductEntity> products) {
        List<Long> subscriptionIds = products.stream()
                .filter(product -> product.getProductType() == ProductType.SUBSCRIPTION)
                .map(ProductEntity::getProductId)
                .toList();
        if (subscriptionIds.isEmpty()) {
            return Map.of();
        }
        return subscriptionDetailRepository.findByProductIdIn(subscriptionIds).stream()
                .collect(Collectors.toMap(SubscriptionDetailEntity::getProductId, Function.identity(), (a, b) -> a));
    }
}

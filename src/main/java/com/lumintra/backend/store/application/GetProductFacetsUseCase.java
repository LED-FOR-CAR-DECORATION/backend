package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.response.ProductFacetsResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheNames;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductPriceRangeRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** PERF-09: storefront filter counts in three grouped queries instead of loading every product page. */
@Service
@RequiredArgsConstructor
public class GetProductFacetsUseCase {

    private final ProductRepository productRepository;

    @Cacheable(value = StoreCacheNames.PRODUCT_FACETS, key = "#productType == null ? 'ALL' : #productType.name()")
    @Transactional(readOnly = true)
    public ProductFacetsResponse execute(ProductType productType) {
        Set<ProductType> scope = productType == null ? EnumSet.allOf(ProductType.class) : EnumSet.of(productType);

        List<ProductFacetsResponse.TypeCount> types = productRepository.countFacetTypes(ProductStatus.PUBLISHED).stream()
                .map(row -> new ProductFacetsResponse.TypeCount(row.productType(), row.total()))
                .sorted(Comparator.comparing(ProductFacetsResponse.TypeCount::productType))
                .toList();

        List<ProductFacetsResponse.TagCount> tags = productRepository.countFacetTags(ProductStatus.PUBLISHED, scope).stream()
                .map(row -> new ProductFacetsResponse.TagCount(row.name(), row.total()))
                .sorted(Comparator.comparingLong(ProductFacetsResponse.TagCount::count).reversed()
                        .thenComparing(ProductFacetsResponse.TagCount::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        ProductPriceRangeRow range = productRepository.findFacetPriceRange(ProductStatus.PUBLISHED, scope);
        long total = range == null || range.total() == null ? 0 : range.total();

        return new ProductFacetsResponse(
                total,
                types,
                tags,
                range == null ? null : range.minPrice(),
                range == null ? null : range.maxPrice());
    }
}

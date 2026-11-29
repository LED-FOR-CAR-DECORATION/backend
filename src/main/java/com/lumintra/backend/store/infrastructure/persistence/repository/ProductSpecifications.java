package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.api.request.ProductFilterRequest;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ProductSpecifications {

    private ProductSpecifications() {}

    public static Specification<ProductEntity> withFilter(ProductFilterRequest request) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // AC03: Strictly hide unpublished or archived products from public view
            predicates.add(cb.equal(root.get("status"), ProductStatus.PUBLISHED));

            if (request == null) {
                return cb.and(predicates.toArray(new Predicate[0]));
            }

            // AC02: Filtering by product type
            if (request.productType() != null) {
                predicates.add(cb.equal(root.get("productType"), request.productType()));
            }

            // AC02: Filtering by category tag
            if (request.categoryTag() != null && !request.categoryTag().isBlank()) {
                Join<ProductEntity, TagEntity> tagJoin = root.join("tags", JoinType.INNER);
                predicates.add(cb.equal(cb.lower(tagJoin.get("name")), request.categoryTag().trim().toLowerCase()));
                if (query != null) {
                    query.distinct(true);
                }
            }

            // PERF-09: any of the given tags (EXISTS keeps one row per product, so paging and sorting stay correct)
            if (request.tags() != null && query != null) {
                Subquery<Long> tagged = query.subquery(Long.class);
                Root<ProductEntity> taggedProduct = tagged.from(ProductEntity.class);
                Join<ProductEntity, TagEntity> taggedTag = taggedProduct.join("tags", JoinType.INNER);
                tagged.select(taggedProduct.get("productId")).where(
                        cb.equal(taggedProduct.get("productId"), root.get("productId")),
                        cb.lower(taggedTag.get("name")).in(request.tags()));
                predicates.add(cb.exists(tagged));
            }

            // PERF-09: free-text search in name, description and tag names
            if (request.q() != null && query != null) {
                String pattern = "%" + escapeLike(request.q().toLowerCase(Locale.ROOT)) + "%";
                Subquery<Long> tagMatch = query.subquery(Long.class);
                Root<ProductEntity> tagMatchProduct = tagMatch.from(ProductEntity.class);
                Join<ProductEntity, TagEntity> tagMatchTag = tagMatchProduct.join("tags", JoinType.INNER);
                tagMatch.select(tagMatchProduct.get("productId")).where(
                        cb.equal(tagMatchProduct.get("productId"), root.get("productId")),
                        cb.like(cb.lower(tagMatchTag.get("name")), pattern, LIKE_ESCAPE));
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("productName")), pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(root.get("description")), pattern, LIKE_ESCAPE),
                        cb.exists(tagMatch)));
            }

            // AC02: Filtering by price range
            if (request.minPrice() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("basePrice"), request.minPrice()));
            }
            if (request.maxPrice() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("basePrice"), request.maxPrice()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** PERF-09: sort keys of the public catalog; null keeps the previous unsorted order. */
    public static Sort toSort(String sort) {
        if (sort == null) {
            return Sort.unsorted();
        }
        return switch (sort) {
            case "newest" -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("productId"));
            case "priceAsc" -> Sort.by(Sort.Order.asc("basePrice"), Sort.Order.asc("productId"));
            case "priceDesc" -> Sort.by(Sort.Order.desc("basePrice"), Sort.Order.asc("productId"));
            case "name" -> Sort.by(Sort.Order.asc("productName"), Sort.Order.asc("productId"));
            case "nameDesc" -> Sort.by(Sort.Order.desc("productName"), Sort.Order.asc("productId"));
            default -> Sort.unsorted();
        };
    }

    private static final char LIKE_ESCAPE = '!';

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    public static Specification<ProductEntity> withManagementFilter(
            ProductType productType,
            ProductStatus status
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (productType != null) {
                predicates.add(cb.equal(root.get("productType"), productType));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}

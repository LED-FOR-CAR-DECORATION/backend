package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.List;

@Repository
public interface ProductRepository extends JpaRepository<ProductEntity, Long>,
        JpaSpecificationExecutor<ProductEntity> {

    Optional<ProductEntity> findFirstByProductName(String productName);
    List<ProductEntity> findAllByProductTypeAndStatusOrderByProductIdDesc(ProductType type, ProductStatus status);

    @EntityGraph(attributePaths = "tags")
    Optional<ProductEntity> findWithTagsByProductIdAndStatusIn(Long productId, Collection<ProductStatus> statuses);

    @EntityGraph(attributePaths = "tags")
    Optional<ProductEntity> findWithTagsByProductId(Long productId);

    @EntityGraph(attributePaths = "tags")
    List<ProductEntity> findAllWithTagsByProductIdIn(Collection<Long> productIds);

    @EntityGraph(attributePaths = "tags")
    List<ProductEntity> findAllWithTagsByStatus(ProductStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select product from ProductEntity product where product.productId = :id")
    Optional<ProductEntity> findForManagementUpdate(@Param("id") long id);

    /** PERF-09: product count per type. */
    @Query("""
            select new com.lumintra.backend.store.infrastructure.persistence.repository.ProductTypeCountRow(p.productType, count(p))
            from ProductEntity p
            where p.status = :status
            group by p.productType
            """)
    List<ProductTypeCountRow> countFacetTypes(@Param("status") ProductStatus status);

    /** PERF-09: product count per tag, limited to the given types. */
    @Query("""
            select new com.lumintra.backend.store.infrastructure.persistence.repository.ProductTagCountRow(t.name, count(distinct p.productId))
            from ProductEntity p join p.tags t
            where p.status = :status and p.productType in :types
            group by t.name
            """)
    List<ProductTagCountRow> countFacetTags(@Param("status") ProductStatus status,
                                                   @Param("types") Collection<ProductType> types);

    /** PERF-09: price bounds and product count, limited to the given types. */
    @Query("""
            select new com.lumintra.backend.store.infrastructure.persistence.repository.ProductPriceRangeRow(min(p.basePrice), max(p.basePrice), count(p))
            from ProductEntity p
            where p.status = :status and p.productType in :types
            """)
    ProductPriceRangeRow findFacetPriceRange(@Param("status") ProductStatus status,
                                                    @Param("types") Collection<ProductType> types);

    /** PERF-15: product count per status, limited to the given types. */
    @Query("""
            select new com.lumintra.backend.store.infrastructure.persistence.repository.ProductStatusCountRow(p.status, count(p))
            from ProductEntity p
            where p.productType in :types
            group by p.status
            """)
    List<ProductStatusCountRow> countByStatusForTypes(@Param("types") Collection<ProductType> types);
}

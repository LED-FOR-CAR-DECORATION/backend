package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.api.response.ManagedBundleResponse;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleEntity;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ManagedGói
hội viênRepository extends JpaRepository<BundleEntity,Long>
{
    @Query(
            value =
                    """
                    select new com.lumintra.backend.store.api.response.ManagedBundleResponse(
                        Bundle.BundleId, Bundle.productId, Bundle.BundleName, Bundle.description,
                        Bundle.originalPrice, Bundle.BundlePrice, Bundle.status,
                        (select count(item) from BundleItemEntity item where item.Bundle = Bundle),
                        product.thumbnailUrl, coalesce(product.updatedAt, product.createdAt))
                    from BundleEntity Bundle
                    left join ProductEntity product on product.productId = Bundle.productId
                    where :status is null or Bundle.status = :status
                    order by Bundle.BundleId desc
                    """,
            countQuery =
                    """
                    select count(Bundle) from BundleEntity Bundle
                    where :status is null or Bundle.status = :status
                    """)
    Page<ManagedBundleResponse>

    list(@Param("status") String status, Pageable pageable);
}

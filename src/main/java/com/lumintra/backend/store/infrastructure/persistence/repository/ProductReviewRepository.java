package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductReviewRepository extends JpaRepository<ProductReviewEntity, Long> {

    Page<ProductReviewEntity> findByProductIdOrderByCreatedAtDescReviewIdDesc(Long productId, Pageable pageable);

    Optional<ProductReviewEntity> findByProductIdAndCustomerId(Long productId, Long customerId);

    @Query("""
            select new com.lumintra.backend.store.infrastructure.persistence.repository.ProductRatingCountRow(r.rating, count(r))
            from ProductReviewEntity r
            where r.productId = :productId
            group by r.rating
            """)
    List<ProductRatingCountRow> countByRating(@Param("productId") Long productId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE product_review
            SET created_at = :createdAt,
                updated_at = :createdAt
            WHERE review_id = :reviewId
            """, nativeQuery = true)
    int updateTimestampsForSeed(
            @Param("reviewId") Long reviewId,
            @Param("createdAt") Instant createdAt);
}

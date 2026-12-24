package com.lumintra.backend.commerce.infrastructure.persistence.repository;

import com.lumintra.backend.commerce.infrastructure.persistence.entity.CustomerSubscriptionEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface CustomerSubscriptionRepository extends JpaRepository<CustomerSubscriptionEntity, Long> {

    boolean existsByCustomerIdAndStatus(Long customerId, String status);

    boolean existsByCustomerIdAndProductIdAndStatus(Long customerId, Long productId, String status);

    boolean existsByOrderItemId(Long orderItemId);

    List<CustomerSubscriptionEntity> findByCustomerIdAndStatusOrderByActivatedAtDesc(Long customerId, String status);

    List<CustomerSubscriptionEntity> findByCustomerIdOrderByActivatedAtDesc(Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from CustomerSubscriptionEntity s
            where s.customerId = :customerId
              and s.status = :status
              and s.remainingCommissionRevisions > 0
            order by s.activatedAt asc, s.subscriptionId asc
            """)
    List<CustomerSubscriptionEntity> findActiveWithRemainingRevisionsForUpdate(
            @Param("customerId") Long customerId,
            @Param("status") String status
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CustomerSubscriptionEntity cs
            SET cs.status = 'REVOKED',
                cs.remainingCommissionRevisions = 0,
                cs.updatedAt = :updatedAt
            WHERE cs.customerId = :customerId
              AND cs.orderItemId IN :orderItemIds
              AND cs.status = 'ACTIVE'
            """)
    int revokeByCustomerIdAndOrderItemIds(
            @Param("customerId") Long customerId,
            @Param("orderItemIds") Collection<Long> orderItemIds,
            @Param("updatedAt") Instant updatedAt);

    /** Bootstrap data only: {@code activated_at} is not updatable through the entity. */
    @Modifying
    @Query(value = "UPDATE customer_subscription SET activated_at = :activatedAt WHERE subscription_id = :subscriptionId",
            nativeQuery = true)
    int updateActivatedAtForSeed(
            @Param("subscriptionId") Long subscriptionId, @Param("activatedAt") Instant activatedAt);
}

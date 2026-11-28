package com.lumintra.backend.commerce.infrastructure.persistence.repository;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {

    Optional<OrderEntity> findByOrderIdAndCustomerId(Long orderId, Long customerId);

    /** PERF-02: staff fulfillment queue size per status (same delivery scope as the staff order list). */
    @Query("""
            SELECT new com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderStatusCountRow(
                o.status,
                COUNT(o)
            )
            FROM OrderEntity o
            WHERE EXISTS (
                SELECT d.deliveryId FROM OrderDeliveryEntity d WHERE d.order.orderId = o.orderId
            )
            GROUP BY o.status
            """)
    List<OrderStatusCountRow> countStaffFulfillmentOrdersByStatus();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OrderEntity o
            SET o.status = :targetStatus,
                o.updatedAt = :updatedAt
            WHERE o.orderId = :orderId
              AND o.status = :expectedStatus
            """)
    int updateStatusIfCurrent(
            @Param("orderId") Long orderId,
            @Param("expectedStatus") OrderStatus expectedStatus,
            @Param("targetStatus") OrderStatus targetStatus,
            @Param("updatedAt") Instant updatedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OrderEntity o
            SET o.status = :targetStatus,
                o.updatedAt = :updatedAt
            WHERE o.orderId = :orderId
              AND o.status IN :allowedStatuses
            """)
    int updateStatusIfIn(
            @Param("orderId") Long orderId,
            @Param("allowedStatuses") Collection<OrderStatus> allowedStatuses,
            @Param("targetStatus") OrderStatus targetStatus,
            @Param("updatedAt") Instant updatedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE "order"
            SET created_at = :createdAt,
                updated_at = :createdAt
            WHERE order_id = :orderId
            """, nativeQuery = true)
    int updateTimestampsForSeed(
            @Param("orderId") Long orderId,
            @Param("createdAt") Instant createdAt);
}

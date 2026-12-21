package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CommissionRequestRepository extends JpaRepository<CommissionRequestEntity, Long> {

    /**
     * Loads a commission with a pessimistic write lock to serialize state transitions
     * (e.g. CMS-18 customer approval) and avoid duplicate side effects.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CommissionRequestEntity c WHERE c.commissionId = :id")
    Optional<CommissionRequestEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CommissionRequestEntity c where c.commissionId = :id")
    Optional<CommissionRequestEntity> findForRevisionConfirmation(@Param("id") Long id);

    Page<CommissionRequestEntity> findAllByCustomerId(Long customerId, Pageable pageable);

    /** PERF-07: completed commissions of a customer that have an accepted submission. */
    List<CommissionRequestEntity> findAllByCustomerIdAndStatusAndApprovedSubmissionIdIsNotNullOrderByUpdatedAtDescCommissionIdDesc(
            Long customerId,
            CommissionStatus status);

    Page<CommissionRequestEntity> findAllByCustomerIdAndStatus(
            Long customerId,
            CommissionStatus status,
            Pageable pageable
    );

    Page<CommissionRequestEntity> findAllByStatus(CommissionStatus status, Pageable pageable);

    /** Commissions a plain staff member may see: unclaimed or assigned to them. {@code status} null = any. */
    @Query("""
            select c from CommissionRequestEntity c
            where (c.assignedStaffId is null or c.assignedStaffId = :staffId)
              and (:status is null or c.status = :status)
            """)
    Page<CommissionRequestEntity> findVisibleToStaff(
            @Param("staffId") Long staffId, @Param("status") CommissionStatus status, Pageable pageable);

    @Query("""
            select c from CommissionRequestEntity c
            where (c.assignedStaffId is null or c.assignedStaffId = :staffId)
              and c.status in :statuses
            """)
    Page<CommissionRequestEntity> findVisibleToStaffByStatusIn(
            @Param("staffId") Long staffId,
            @Param("statuses") Collection<CommissionStatus> statuses,
            Pageable pageable);

    /** PERF-03: chat conversations of a customer (statuses = chat-readable). */
    Page<CommissionRequestEntity> findAllByCustomerIdAndStatusIn(
            Long customerId,
            Collection<CommissionStatus> statuses,
            Pageable pageable
    );

    /** PERF-03: all chat conversations visible to internal staff. */
    Page<CommissionRequestEntity> findAllByStatusIn(Collection<CommissionStatus> statuses, Pageable pageable);

    /** PERF-03: chat conversations assigned to one staff member. */
    Page<CommissionRequestEntity> findAllByAssignedStaffIdAndStatusIn(
            Long assignedStaffId,
            Collection<CommissionStatus> statuses,
            Pageable pageable
    );

    Page<CommissionRequestEntity> findAllByAssignedDesignerId(Long assignedDesignerId, Pageable pageable);

    Page<CommissionRequestEntity> findAllByAssignedDesignerIdAndStatus(
            Long assignedDesignerId,
            CommissionStatus status,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select commission from CommissionRequestEntity commission where commission.commissionId = :id")
    Optional<CommissionRequestEntity> findForRevisionCard(@Param("id") Long id);

    /** CMS-28: ids of commissions in {@code status} whose SLA deadline is at or before {@code now}, oldest first. */
    @Query("""
            select c.commissionId from CommissionRequestEntity c
            where c.status = :status and c.slaDueAt is not null and c.slaDueAt <= :now
            order by c.slaDueAt asc, c.commissionId asc""")
    List<Long> findIdsWithSlaDueAtOrBefore(@Param("status") CommissionStatus status, @Param("now") Instant now);

    /** CMS-27: ids of PREVIEW_DELIVERED commissions whose auto-complete deadline is at or before {@code now}, oldest first. */
    @Query("""
            select c.commissionId from CommissionRequestEntity c
            where c.status = com.lumintra.backend.commission.domain.model.CommissionStatus.PREVIEW_DELIVERED
              and c.autoCompleteAt is not null and c.autoCompleteAt <= :now
            order by c.autoCompleteAt asc, c.commissionId asc""")
    List<Long> findIdsDueForAutoCompletion(@Param("now") Instant now);

    /** CMS-28: flags every not-yet-flagged commission in {@code statuses} whose SLA deadline has passed. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CommissionRequestEntity c
            set c.isSlaOverdue = true, c.updatedAt = :now
            where c.isSlaOverdue = false and c.slaDueAt is not null and c.slaDueAt < :now
              and c.status in :statuses""")
    int flagSlaOverdue(@Param("statuses") Collection<CommissionStatus> statuses, @Param("now") Instant now);

    List<CommissionRequestEntity> findByStatusInAndSlaDueAtLessThanEqualOrderBySlaDueAtAsc(
            Collection<CommissionStatus> statuses, Instant until, Limit limit);

    List<CommissionRequestEntity> findByStatusInAndSlaDueAtLessThanEqualAndAssignedDesignerIdOrderBySlaDueAtAsc(
            Collection<CommissionStatus> statuses, Instant until, Long assignedDesignerId, Limit limit);

    List<CommissionRequestEntity> findByStatusInAndSlaDueAtLessThanEqualAndAssignedStaffIdOrderBySlaDueAtAsc(
            Collection<CommissionStatus> statuses, Instant until, Long assignedStaffId, Limit limit);

    long countByAssignedDesignerIdAndStatus(Long assignedDesignerId, CommissionStatus status);

    /** Commissions in {@code statuses} per designer; designers without any are absent. */
    @Query("""
            select new com.lumintra.backend.commission.infrastructure.persistence.repository.DesignerWorkloadRow(
                c.assignedDesignerId, count(c))
            from CommissionRequestEntity c
            where c.assignedDesignerId in :designerIds and c.status in :statuses
            group by c.assignedDesignerId
            """)
    List<DesignerWorkloadRow> countByDesigner(
            @Param("designerIds") Collection<Long> designerIds,
            @Param("statuses") Collection<CommissionStatus> statuses);

    boolean existsByTitle(String title);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE commission
            SET created_at = :createdAt,
                updated_at = :updatedAt
            WHERE commission_id = :commissionId
            """, nativeQuery = true)
    int updateTimestampsForSeed(
            @Param("commissionId") Long commissionId,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);
}

package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionDrawingDeadlineEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CommissionDrawingDeadlineRepository extends JpaRepository<CommissionDrawingDeadlineEntity, Long> {

    /** The deadline the designer is currently working against; at most one per commission. */
    Optional<CommissionDrawingDeadlineEntity> findByCommissionIdAndSubmittedAtIsNullAndReleasedAtIsNull(Long commissionId);

    /** Commissions still being drawn whose deadline has passed and is not flagged yet, oldest first. */
    @Query("""
            select d.commissionId from CommissionDrawingDeadlineEntity d
            join CommissionRequestEntity c on c.commissionId = d.commissionId
            where d.submittedAt is null and d.releasedAt is null and d.lateAt is null and d.dueAt < :now
              and c.status = com.lumintra.backend.commission.domain.model.CommissionStatus.IN_PROGRESS
            order by d.dueAt asc, d.drawingDeadlineId asc""")
    List<Long> findCommissionIdsWithMissedDeadline(@Param("now") Instant now);

    /** Per designer, over deadlines whose outcome is known; designers without any are absent. */
    @Query("""
            select new com.lumintra.backend.commission.infrastructure.persistence.repository.DesignerPunctualityRow(
                d.designerId,
                count(distinct d.commissionId),
                count(distinct case when d.lateAt is not null then d.commissionId end),
                count(d.lateAt))
            from CommissionDrawingDeadlineEntity d
            where d.designerId in :designerIds and (d.submittedAt is not null or d.lateAt is not null)
            group by d.designerId""")
    List<DesignerPunctualityRow> summarizeByDesigner(@Param("designerIds") Collection<Long> designerIds);
}

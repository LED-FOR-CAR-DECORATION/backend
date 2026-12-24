package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CommissionSubmissionRepository extends JpaRepository<CommissionSubmissionEntity, Long> {

    List<CommissionSubmissionEntity> findAllByCommissionIdOrderByVersionNumberAscSubmissionIdAsc(Long commissionId);

    List<CommissionSubmissionEntity> findAllByCommissionIdAndStatusInOrderByVersionNumberAscSubmissionIdAsc(
            Long commissionId,
            Collection<CommissionSubmissionStatus> statuses);

    Optional<CommissionSubmissionEntity> findTopByCommissionIdOrderByVersionNumberDesc(Long commissionId);

    /** PERF-07: accepted submissions of many commissions in one query. */
    List<CommissionSubmissionEntity> findAllBySubmissionIdInAndStatus(
            Collection<Long> submissionIds,
            CommissionSubmissionStatus status);

    Optional<CommissionSubmissionEntity> findBySubmissionIdAndCommissionId(Long submissionId, Long commissionId);

    Optional<CommissionSubmissionEntity> findTopByCommissionIdAndStatusOrderByVersionNumberDesc(
            Long commissionId,
            CommissionSubmissionStatus status);

    /** Bootstrap data only: {@code created_at} is not updatable through the entity. */
    @Modifying
    @Query(value = "UPDATE commission_submission SET created_at = :createdAt WHERE submission_id = :submissionId", nativeQuery = true)
    int updateCreatedAtForSeed(@Param("submissionId") Long submissionId, @Param("createdAt") Instant createdAt);
}

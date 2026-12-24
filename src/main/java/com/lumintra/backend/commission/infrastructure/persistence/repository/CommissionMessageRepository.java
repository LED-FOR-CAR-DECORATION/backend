package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.domain.model.CommissionMessageType;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CommissionMessageRepository extends JpaRepository<CommissionMessageEntity, Long> {

    Optional<CommissionMessageEntity>
            findFirstByCommissionIdAndMessageTypeOrderByCreatedAtDescMessageIdDesc(
                    Long commissionId, CommissionMessageType messageType);
    Optional<CommissionMessageEntity> findFirstByCommissionIdAndMessageTypeOrderByMessageIdDesc(
            Long commissionId, CommissionMessageType messageType);

    List<CommissionMessageEntity> findAllByCommissionIdOrderByCreatedAtAsc(Long commissionId);

    /**
     * PERF-03: latest message of each given commission in one query. {@code messageId} is an IDENTITY column, so the
     * highest id is the newest message. Portable JPQL (no DISTINCT ON) so it also runs on the H2 test database.
     */
    @Query("""
            select m from CommissionMessageEntity m
            where m.messageId in (
                select max(m2.messageId) from CommissionMessageEntity m2
                where m2.commissionId in :commissionIds
                group by m2.commissionId)""")
    List<CommissionMessageEntity> findLastMessagesByCommissionIds(@Param("commissionIds") Collection<Long> commissionIds);

    /** PERF-04: messages newer than {@code afterMessageId}, oldest first (catch-up after reconnect / polling). */
    List<CommissionMessageEntity> findByCommissionIdAndMessageIdGreaterThanOrderByMessageIdAsc(
            Long commissionId, Long afterMessageId, Limit limit);

    /** PERF-04: messages older than {@code beforeMessageId}, newest first (caller reverses for display). */
    List<CommissionMessageEntity> findByCommissionIdAndMessageIdLessThanOrderByMessageIdDesc(
            Long commissionId, Long beforeMessageId, Limit limit);

    /** Bootstrap data only: {@code created_at} is not updatable through the entity. */
    @Modifying
    @Query(value = "UPDATE commission_message SET created_at = :createdAt WHERE message_id = :messageId", nativeQuery = true)
    int updateCreatedAtForSeed(@Param("messageId") Long messageId, @Param("createdAt") Instant createdAt);
}

package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CommissionPriceConfigRepository extends JpaRepository<CommissionPriceConfigEntity, Long> {

    Optional<CommissionPriceConfigEntity> findByRuleKey(String ruleKey);

    boolean existsByRuleKey(String ruleKey);

    boolean existsByRuleKeyIgnoreCase(String ruleKey);
    boolean existsByIsActiveTrueAndDependsOnOptionIdIn(Collection<Long> optionIds);

    List<CommissionPriceConfigEntity> findAllByIsActiveTrueAndDependsOnOptionIdIn(Collection<Long> optionIds);

    List<CommissionPriceConfigEntity> findAllByIsActiveTrueOrderByDisplayOrderAsc();

    List<CommissionPriceConfigEntity> findAllByOrderByDisplayOrderAsc();

    /** PERF-22: every rule (active and inactive) with its options in one query. */
    @Query("SELECT DISTINCT c FROM CommissionPriceConfigEntity c LEFT JOIN FETCH c.options ORDER BY c.displayOrder ASC")
    List<CommissionPriceConfigEntity> findAllWithOptionsOrderByDisplayOrderAsc();

    @Query("SELECT DISTINCT c FROM CommissionPriceConfigEntity c LEFT JOIN FETCH c.options o WHERE c.isActive = true ORDER BY c.displayOrder ASC")
    List<CommissionPriceConfigEntity> findActiveWithActiveOptions();

    List<CommissionPriceConfigEntity> findByIsSystemAndIsActiveOrderByDisplayOrderAsc(boolean isSystem, boolean isActive);
}

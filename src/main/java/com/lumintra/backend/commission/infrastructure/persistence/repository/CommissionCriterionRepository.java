package com.lumintra.backend.commission.infrastructure.persistence.repository;

import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionCriterionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommissionCriterionRepository extends JpaRepository<CommissionCriterionEntity, Long> {

    List<CommissionCriterionEntity> findByCommissionId(Long commissionId);
}

package com.lumintra.backend.iam.infrastructure.persistence.repository;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignCriterionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DesignCriterionRepository extends JpaRepository<DesignCriterionEntity, Long> {

    List<DesignCriterionEntity> findByActiveTrueOrderByNameAscCriterionIdAsc();

    Optional<DesignCriterionEntity> findByCriterionIdAndActiveTrue(Long criterionId);

    Optional<DesignCriterionEntity> findByNormalizedName(String normalizedName);
}

package com.lumintra.backend.iam.infrastructure.persistence.repository;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerCriterionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DesignerCriterionRepository extends JpaRepository<DesignerCriterionEntity, Long> {

    List<DesignerCriterionEntity> findByEmployeeId(Long employeeId);

    @Query("""
            select link from DesignerCriterionEntity link join fetch link.criterion c
            where link.employeeId in :employeeIds and c.active = true
            order by c.name, c.criterionId
            """)
    List<DesignerCriterionEntity> findActiveByEmployeeIds(@Param("employeeIds") Collection<Long> employeeIds);
}

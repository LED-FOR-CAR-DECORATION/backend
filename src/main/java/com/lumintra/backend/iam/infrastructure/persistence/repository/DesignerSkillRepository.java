package com.lumintra.backend.iam.infrastructure.persistence.repository;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerSkillEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DesignerSkillRepository extends JpaRepository<DesignerSkillEntity, Long> {

    List<DesignerSkillEntity> findByEmployeeIdOrderBySkillIdAsc(Long employeeId);

    List<DesignerSkillEntity> findByEmployeeIdInOrderBySkillIdAsc(Collection<Long> employeeIds);

    Optional<DesignerSkillEntity> findBySkillIdAndEmployeeId(Long skillId, Long employeeId);

    /** One display name per distinct skill held by at least one active designer. */
    @Query("""
            select min(s.name)
            from DesignerSkillEntity s, EmployeeEntity e
            where e.employeeId = s.employeeId
              and e.role.roleName = 'DESIGNER'
              and e.account.status = com.lumintra.backend.iam.domain.model.AccountStatus.ACTIVE
            group by s.normalizedName
            order by s.normalizedName
            """)
    List<String> findActiveDesignerSkillNames();
}

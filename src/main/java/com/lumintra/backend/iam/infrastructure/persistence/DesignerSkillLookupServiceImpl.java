package com.lumintra.backend.iam.infrastructure.persistence;

import com.lumintra.backend.iam.domain.service.DesignerSkillLookupService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerSkillEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerSkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DesignerSkillLookupServiceImpl implements DesignerSkillLookupService {

    private final DesignerSkillRepository designerSkillRepository;

    @Override
    public Map<Long, List<String>> findSkillNamesByEmployeeIds(Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        return designerSkillRepository.findByEmployeeIdInOrderBySkillIdAsc(employeeIds).stream()
                .collect(Collectors.groupingBy(
                        DesignerSkillEntity::getEmployeeId,
                        Collectors.mapping(DesignerSkillEntity::getName, Collectors.toList())));
    }

    @Override
    public List<String> findActiveDesignerSkillNames() {
        return designerSkillRepository.findActiveDesignerSkillNames();
    }
}

package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.domain.service.DesignCriterionLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerCriterionRepository;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Which criteria a designer has: set by the designer for themselves, or by a manager for any designer. */
@Service
@RequiredArgsConstructor
public class ManageDesignerCriteriaUseCase {

    private static final Logger log = LoggerFactory.getLogger(ManageDesignerCriteriaUseCase.class);
    private static final Set<String> DESIGNER_ROLE = Set.of("DESIGNER");

    private final DesignCriterionRepository criteria;
    private final DesignerCriterionRepository links;
    private final DesignCriterionLookupService lookup;
    private final EmployeeLookupService employees;
    private final InternalEmployeeAccessService employeeAccess;

    @Transactional(readOnly = true)
    public List<DesignCriterionSnapshot> listOwn(String subject) {
        return current(employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE));
    }

    @Transactional
    public List<DesignCriterionSnapshot> replaceOwn(String subject, List<Long> criterionIds) {
        return replace(employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE), criterionIds);
    }

    @Transactional
    public List<DesignCriterionSnapshot> replaceFor(Long designerId, List<Long> criterionIds) {
        if (!employees.isActiveDesigner(designerId)) {
            throw new UserNotFoundException("Active designer not found with id: " + designerId);
        }
        return replace(designerId, criterionIds);
    }

    private List<DesignCriterionSnapshot> replace(Long designerId, List<Long> criterionIds) {
        Set<Long> wanted = new HashSet<>(lookup.requireActiveIds(criterionIds));
        // Links to criteria hidden by a manager stay, so bringing the criterion back restores them.
        for (DesignerCriterionEntity link : links.findByEmployeeId(designerId)) {
            boolean keep = wanted.remove(link.getCriterion().getCriterionId());
            if (!keep && link.getCriterion().isActive()) {
                links.delete(link);
            }
        }
        wanted.forEach(id -> links.save(DesignerCriterionEntity.link(designerId, criteria.getReferenceById(id))));
        links.flush();
        List<DesignCriterionSnapshot> saved = current(designerId);
        log.info("Designer criteria replaced [designerId={}] [count={}]", designerId, saved.size());
        return saved;
    }

    private List<DesignCriterionSnapshot> current(Long designerId) {
        return lookup.findByDesignerIds(List.of(designerId)).getOrDefault(designerId, List.of());
    }
}

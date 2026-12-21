package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.response.DesignerSkillsResponse;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.SkillPointRules;
import com.lumintra.backend.iam.domain.service.DesignCriterionLookupService;
import com.lumintra.backend.iam.domain.service.DesignerCompletedWorkLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerCriterionRepository;
import com.lumintra.backend.shared.exception.iam.SkillPointsExceededException;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a designer's skill points are spent on criteria: set by the designer for themselves, or by a manager for any
 * designer. Points put into a criterion a manager later removed are free to spend again.
 */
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
    private final DesignerCompletedWorkLookupService completedWork;

    @Transactional(readOnly = true)
    public DesignerSkillsResponse listOwn(String subject) {
        return current(employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE));
    }

    @Transactional
    public DesignerSkillsResponse replaceOwn(String subject, Map<Long, Integer> points) {
        return replace(employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE), points);
    }

    @Transactional
    public DesignerSkillsResponse replaceFor(Long designerId, Map<Long, Integer> points) {
        if (!employees.isActiveDesigner(designerId)) {
            throw new UserNotFoundException("Active designer not found with id: " + designerId);
        }
        return replace(designerId, points);
    }

    private DesignerSkillsResponse replace(Long designerId, Map<Long, Integer> points) {
        lookup.requireActiveIds(points.keySet());
        long total = SkillPointRules.totalPoints(completedWork.countCompletedCommissions(designerId));
        long spent = points.values().stream().mapToLong(Integer::longValue).sum();
        if (spent > total) {
            throw new SkillPointsExceededException(spent, total);
        }
        Map<Long, Integer> added = new HashMap<>(points);
        // Links to criteria hidden by a manager stay, so bringing the criterion back restores them.
        for (DesignerCriterionEntity link : links.findByEmployeeId(designerId)) {
            Integer wanted = added.remove(link.getCriterion().getCriterionId());
            if (wanted != null) {
                link.changePoints(wanted);
            } else if (link.getCriterion().isActive()) {
                links.delete(link);
            }
        }
        added.forEach((id, value) ->
                links.save(DesignerCriterionEntity.link(designerId, criteria.getReferenceById(id), value)));
        links.flush();
        log.info("Designer skill points replaced [designerId={}] [count={}] [spent={}] [total={}]",
                designerId, points.size(), spent, total);
        return current(designerId);
    }

    private DesignerSkillsResponse current(Long designerId) {
        List<DesignerCriterionSnapshot> own =
                lookup.findByDesignerIds(List.of(designerId)).getOrDefault(designerId, List.of());
        long completed = completedWork.countCompletedCommissions(designerId);
        long total = SkillPointRules.totalPoints(completed);
        long spent = own.stream().mapToLong(DesignerCriterionSnapshot::points).sum();
        return new DesignerSkillsResponse(total, Math.max(0, total - spent), completed, own);
    }
}

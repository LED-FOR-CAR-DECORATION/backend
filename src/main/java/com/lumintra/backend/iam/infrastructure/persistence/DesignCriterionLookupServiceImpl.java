package com.lumintra.backend.iam.infrastructure.persistence;

import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import com.lumintra.backend.iam.domain.service.DesignCriterionLookupService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerCriterionRepository;
import com.lumintra.backend.shared.exception.iam.DesignCriterionNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DesignCriterionLookupServiceImpl implements DesignCriterionLookupService {

    private final DesignCriterionRepository criteria;
    private final DesignerCriterionRepository links;

    @Override
    public Map<Long, List<DesignerCriterionSnapshot>> findByDesignerIds(Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        return links.findActiveByEmployeeIds(employeeIds).stream()
                .collect(Collectors.groupingBy(
                        DesignerCriterionEntity::getEmployeeId,
                        Collectors.mapping(
                                link -> new DesignerCriterionSnapshot(
                                        link.getCriterion().getCriterionId(),
                                        link.getCriterion().getName(),
                                        link.getPoints()),
                                Collectors.toList())));
    }

    @Override
    public List<DesignCriterionSnapshot> findByIds(Collection<Long> criterionIds) {
        if (criterionIds == null || criterionIds.isEmpty()) {
            return List.of();
        }
        return criteria.findAllById(criterionIds).stream()
                .map(DesignCriterionLookupServiceImpl::toSnapshot)
                .sorted(Comparator.comparing(DesignCriterionSnapshot::name))
                .toList();
    }

    @Override
    public List<Long> requireActiveIds(Collection<Long> criterionIds) {
        if (criterionIds == null || criterionIds.isEmpty()) {
            return List.of();
        }
        List<Long> requested = criterionIds.stream().distinct().toList();
        Set<Long> active = criteria.findAllById(requested).stream()
                .filter(DesignCriterionEntity::isActive)
                .map(DesignCriterionEntity::getCriterionId)
                .collect(Collectors.toSet());
        requested.stream().filter(id -> !active.contains(id)).findFirst().ifPresent(id -> {
            throw new DesignCriterionNotFoundException(id);
        });
        return requested;
    }

    private static DesignCriterionSnapshot toSnapshot(DesignCriterionEntity criterion) {
        return new DesignCriterionSnapshot(criterion.getCriterionId(), criterion.getName());
    }
}

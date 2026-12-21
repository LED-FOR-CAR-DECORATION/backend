package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import com.lumintra.backend.shared.exception.iam.DesignCriterionConflictException;
import com.lumintra.backend.shared.exception.iam.DesignCriterionNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The shared list of design criteria, maintained by managers. */
@Service
@RequiredArgsConstructor
public class ManageDesignCriteriaUseCase {

    private static final Logger log = LoggerFactory.getLogger(ManageDesignCriteriaUseCase.class);

    private final DesignCriterionRepository criteria;

    @Transactional(readOnly = true)
    public List<DesignCriterionSnapshot> list() {
        return criteria.findByActiveTrueOrderByNameAscCriterionIdAsc().stream()
                .map(ManageDesignCriteriaUseCase::toSnapshot)
                .toList();
    }

    /** Adding a name that was removed earlier brings that criterion back, with its designers. */
    @Transactional
    public DesignCriterionSnapshot create(String name) {
        DesignCriterionEntity criterion = criteria.findByNormalizedName(DesignCriterionEntity.normalize(name))
                .orElse(null);
        if (criterion == null) {
            criterion = DesignCriterionEntity.create(name);
        } else if (criterion.isActive()) {
            throw new DesignCriterionConflictException(criterion.getName());
        } else {
            criterion.rename(name);
            criterion.activate();
        }
        DesignCriterionSnapshot saved = save(criterion);
        log.info("Design criterion created [criterionId={}]", saved.criterionId());
        return saved;
    }

    @Transactional
    public DesignCriterionSnapshot rename(Long criterionId, String name) {
        DesignCriterionEntity criterion = requireActive(criterionId);
        criteria.findByNormalizedName(DesignCriterionEntity.normalize(name))
                .filter(other -> !other.getCriterionId().equals(criterionId))
                .ifPresent(other -> {
                    throw new DesignCriterionConflictException(other.getName());
                });
        criterion.rename(name);
        DesignCriterionSnapshot saved = save(criterion);
        log.info("Design criterion renamed [criterionId={}]", criterionId);
        return saved;
    }

    @Transactional
    public void remove(Long criterionId) {
        DesignCriterionEntity criterion = requireActive(criterionId);
        criterion.deactivate();
        criteria.save(criterion);
        log.info("Design criterion removed [criterionId={}]", criterionId);
    }

    private DesignCriterionEntity requireActive(Long criterionId) {
        return criteria.findByCriterionIdAndActiveTrue(criterionId)
                .orElseThrow(() -> new DesignCriterionNotFoundException(criterionId));
    }

    private DesignCriterionSnapshot save(DesignCriterionEntity criterion) {
        try {
            return toSnapshot(criteria.saveAndFlush(criterion));
        } catch (DataIntegrityViolationException ex) {
            // Two simultaneous requests for the same name: the unique constraint decides.
            throw new DesignCriterionConflictException(criterion.getName());
        }
    }

    private static DesignCriterionSnapshot toSnapshot(DesignCriterionEntity criterion) {
        return new DesignCriterionSnapshot(criterion.getCriterionId(), criterion.getName());
    }
}

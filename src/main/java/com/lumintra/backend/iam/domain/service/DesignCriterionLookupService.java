package com.lumintra.backend.iam.domain.service;

import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Read-only boundary exposed by IAM so other modules can match designers by criteria. */
public interface DesignCriterionLookupService {

    /** @return employeeId to active criteria with points, sorted by name; designers without any are absent. */
    Map<Long, List<DesignerCriterionSnapshot>> findByDesignerIds(Collection<Long> employeeIds);

    /** Criteria by id sorted by name, including ones a manager has since removed. Unknown ids are skipped. */
    List<DesignCriterionSnapshot> findByIds(Collection<Long> criterionIds);

    /**
     * @return the distinct ids, all of them active
     * @throws com.lumintra.backend.shared.exception.iam.DesignCriterionNotFoundException when one is unknown or removed
     */
    List<Long> requireActiveIds(Collection<Long> criterionIds);
}

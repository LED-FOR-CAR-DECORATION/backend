package com.lumintra.backend.iam.domain.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Read-only boundary exposed by IAM so other modules can show and filter by designer skills. */
public interface DesignerSkillLookupService {

    /** @return employeeId to skill names in the order they were added; designers without skills are absent. */
    Map<Long, List<String>> findSkillNamesByEmployeeIds(Collection<Long> employeeIds);

    /** Distinct skills held by at least one active designer, for the staff filter. */
    List<String> findActiveDesignerSkillNames();
}

package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.request.AddDesignerSkillRequest;
import com.lumintra.backend.iam.api.response.DesignerSkillResponse;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerSkillEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerSkillRepository;
import com.lumintra.backend.shared.exception.iam.DesignerSkillConflictException;
import com.lumintra.backend.shared.exception.iam.DesignerSkillNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/** A designer lists, adds and removes their own skills. Skills of other designers are never reachable. */
@Service
@RequiredArgsConstructor
public class ManageDesignerSkillsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ManageDesignerSkillsUseCase.class);
    private static final Set<String> DESIGNER_ROLE = Set.of("DESIGNER");

    public static final int MAX_SKILLS_PER_DESIGNER = 20;

    private final DesignerSkillRepository designerSkillRepository;
    private final InternalEmployeeAccessService employeeAccess;

    @Transactional(readOnly = true)
    public List<DesignerSkillResponse> list(String subject) {
        Long designerId = employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE);
        return designerSkillRepository.findByEmployeeIdOrderBySkillIdAsc(designerId).stream()
                .map(ManageDesignerSkillsUseCase::toResponse)
                .toList();
    }

    @Transactional
    public DesignerSkillResponse add(String subject, AddDesignerSkillRequest request) {
        Long designerId = employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE);
        DesignerSkillEntity skill = DesignerSkillEntity.create(designerId, request.name());

        List<DesignerSkillEntity> existing = designerSkillRepository.findByEmployeeIdOrderBySkillIdAsc(designerId);
        if (existing.stream().anyMatch(item -> item.getNormalizedName().equals(skill.getNormalizedName()))) {
            throw DesignerSkillConflictException.duplicate(skill.getName());
        }
        if (existing.size() >= MAX_SKILLS_PER_DESIGNER) {
            throw DesignerSkillConflictException.limitReached(MAX_SKILLS_PER_DESIGNER);
        }

        try {
            DesignerSkillEntity saved = designerSkillRepository.saveAndFlush(skill);
            log.info("Designer skill added [skillId={}] [designerId={}]", saved.getSkillId(), designerId);
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            // Two simultaneous requests for the same skill: the unique constraint decides.
            throw DesignerSkillConflictException.duplicate(skill.getName());
        }
    }

    @Transactional
    public void remove(String subject, Long skillId) {
        Long designerId = employeeAccess.requireActiveEmployeeId(subject, DESIGNER_ROLE);
        DesignerSkillEntity skill = designerSkillRepository.findBySkillIdAndEmployeeId(skillId, designerId)
                .orElseThrow(() -> new DesignerSkillNotFoundException(skillId));
        designerSkillRepository.delete(skill);
        log.info("Designer skill removed [skillId={}] [designerId={}]", skillId, designerId);
    }

    private static DesignerSkillResponse toResponse(DesignerSkillEntity skill) {
        return new DesignerSkillResponse(skill.getSkillId(), skill.getName(), skill.getCreatedAt());
    }
}

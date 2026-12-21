package com.lumintra.backend.shared.exception.iam;

public class DesignerSkillNotFoundException extends RuntimeException {
    public DesignerSkillNotFoundException(Long skillId) {
        super("Skill not found: " + skillId);
    }
}

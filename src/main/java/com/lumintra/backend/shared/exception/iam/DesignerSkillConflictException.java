package com.lumintra.backend.shared.exception.iam;

public class DesignerSkillConflictException extends RuntimeException {

    private final String code;

    private DesignerSkillConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public static DesignerSkillConflictException duplicate(String name) {
        return new DesignerSkillConflictException(
                "DESIGNER_SKILL_ALREADY_EXISTS", "You already have the skill \"" + name + "\".");
    }

    public static DesignerSkillConflictException limitReached(int max) {
        return new DesignerSkillConflictException(
                "DESIGNER_SKILL_LIMIT_REACHED", "A designer can list at most " + max + " skills.");
    }

    public String getCode() {
        return code;
    }
}

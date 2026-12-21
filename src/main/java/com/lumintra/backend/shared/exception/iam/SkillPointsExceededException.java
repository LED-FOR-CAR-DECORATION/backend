package com.lumintra.backend.shared.exception.iam;

public class SkillPointsExceededException extends RuntimeException {

    public SkillPointsExceededException(long spent, long total) {
        super("The allocation uses " + spent + " skill points but only " + total + " are available.");
    }
}

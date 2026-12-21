package com.lumintra.backend.shared.exception.iam;

public class SkillPointsLockedException extends RuntimeException {

    public SkillPointsLockedException(Long criterionId, int saved) {
        super("Criterion " + criterionId + " already has " + saved + " saved skill points, which cannot be taken back.");
    }
}

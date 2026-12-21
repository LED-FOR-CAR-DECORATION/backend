package com.lumintra.backend.iam.domain.model;

/** How many skill points a designer has to spend on criteria. */
public final class SkillPointRules {

    public static final int STARTING_POINTS = 10;
    public static final int MAX_POINTS_PER_CRITERION = 10;

    private SkillPointRules() {}

    /** Every completed commission is worth one point. */
    public static long totalPoints(long completedCommissions) {
        return STARTING_POINTS + completedCommissions;
    }
}

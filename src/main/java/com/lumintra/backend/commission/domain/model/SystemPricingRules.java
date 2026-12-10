package com.lumintra.backend.commission.domain.model;


/**
 * Rule keys of the system pricing rules seeded at startup. Code that needs a specific rule (for example
 * the LED matrix size) looks it up by these keys; every rule and option can still be soft-deleted by staff.
 */
public final class SystemPricingRules {

    public static final String FORMAT_TYPE = "FORMAT_TYPE";
    public static final String MATRIX_SIZE = "MATRIX_SIZE";
    public static final String FRAME_RANGE = "FRAME_RANGE";

    private SystemPricingRules() {
    }
}

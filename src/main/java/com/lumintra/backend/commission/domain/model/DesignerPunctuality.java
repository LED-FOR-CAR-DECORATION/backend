package com.lumintra.backend.commission.domain.model;

/**
 * How reliably a designer meets drawing deadlines.
 *
 * @param ratedCommissions commissions the designer handed a drawing in for, or was late on
 * @param lateCommissions  those of them with at least one missed deadline
 * @param lateFlags        missed deadlines; one commission can have several, one per drawing round
 */
public record DesignerPunctuality(long ratedCommissions, long lateCommissions, long lateFlags) {

    public static final DesignerPunctuality NO_DATA = new DesignerPunctuality(0, 0, 0);

    public long onTimeCommissions() {
        return ratedCommissions - lateCommissions;
    }

    /** Share used for ranking; a designer without rated work counts as fully on time. */
    public double rankingRate() {
        return ratedCommissions == 0 ? 1.0 : (double) onTimeCommissions() / ratedCommissions;
    }

    /** Whole percent, rounded down so that 100 always means never late; null without rated work. */
    public Integer onTimePercent() {
        return ratedCommissions == 0 ? null : (int) (onTimeCommissions() * 100 / ratedCommissions);
    }
}

package com.fis.OS.entity.enums;

/**
 * Ordered stages of a project lifecycle, from initial requirements through final handover.
 * Each stage carries an ordinal position and a progress percentage.
 *
 * @author Claude Code
 */
public enum ProjectStage {

    REQUIREMENTS(0),
    SIGN_OFF(1),
    BUILD(2),
    HANDOVER(3);

    private final int order;

    ProjectStage(int order) {
        this.order = order;
    }

    /**
     * Returns the ordinal position of this stage (0-based).
     *
     * @return stage order
     */
    public int getOrder() {
        return order;
    }

    /**
     * Returns the percentage of overall project progress represented by this stage.
     *
     * @return progress percentage (10, 30, 75, or 100)
     */
    public int getProgress() {
        return switch (this) {
            case REQUIREMENTS -> 10;
            case SIGN_OFF -> 30;
            case BUILD -> 75;
            case HANDOVER -> 100;
        };
    }
}

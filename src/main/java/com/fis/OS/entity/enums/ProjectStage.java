package com.fis.OS.entity.enums;

/**
 * Ordered stages of a project lifecycle, from initial requirements through final handover.
 * Each stage carries an ordinal position and a progress percentage.
 *
 * @author Claude Code
 */
public enum ProjectStage {

    REQUIREMENTS(0),
    DESIGN(1),
    SIGN_OFF(2),
    BUILD(3),
    HANDOVER(4);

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
     * @return progress percentage (8, 28, 52, 68, or 100)
     */
    public int getProgress() {
        return switch (this) {
            case REQUIREMENTS -> 8;
            case DESIGN -> 28;
            case SIGN_OFF -> 52;
            case BUILD -> 68;
            case HANDOVER -> 100;
        };
    }
}

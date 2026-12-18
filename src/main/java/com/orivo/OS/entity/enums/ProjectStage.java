package com.orivo.OS.entity.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Ordered stages of a project lifecycle, from initial requirements through final handover.
 * Each stage carries an ordinal position and a progress percentage.
 * <p>
 * Derived value only (US-67, SD-epic-3 §23): never stored and never returned as a field; it is
 * {@link ProjectStep#getStage()} and is used for progress, the admin list {@code ?stage=} filter and the dashboard
 * pipeline keys.
 *
 * @author Claude Code
 */
public enum ProjectStage {

    REQUIREMENTS(0),
    CONFIRM(1),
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
            case CONFIRM -> 30;
            case BUILD -> 75;
            case HANDOVER -> 100;
        };
    }

    /**
     * Returns every step whose derived stage is this stage (used by the admin list stage filter).
     *
     * @return the steps of this stage (never empty)
     */
    public Set<ProjectStep> steps() {
        Set<ProjectStep> result = EnumSet.noneOf(ProjectStep.class);
        for (ProjectStep step : ProjectStep.values()) {
            if (step.getStage() == this) {
                result.add(step);
            }
        }
        return result;
    }
}

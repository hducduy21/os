package com.orivo.OS.entity.enums;

/**
 * Customer's expected delivery urgency for the project.
 *
 * @author Claude Code
 */
public enum ProjectTimeline {
    /** Must be completed in less than 10 days. */
    URGENT,
    /** No fixed deadline — the Orivo team estimates the delivery timeline. */
    ORIVO_ESTIMATE,
    /** Ongoing or continuous development. */
    LONG_TERM
}

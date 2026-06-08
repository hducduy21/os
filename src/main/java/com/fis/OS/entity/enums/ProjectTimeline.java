package com.fis.OS.entity.enums;

/**
 * Customer's expected delivery urgency for the project.
 *
 * @author Claude Code
 */
public enum ProjectTimeline {
    /** Must be completed in less than 10 days. */
    URGENT,
    /** No fixed deadline — flexible timeline. */
    FLEX,
    /** Ongoing or continuous development. */
    LONG_TERM
}

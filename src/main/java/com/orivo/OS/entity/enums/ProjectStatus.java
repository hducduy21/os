package com.orivo.OS.entity.enums;

/**
 * High-level lifecycle status of a project.
 *
 * @author Claude Code
 */
public enum ProjectStatus {
    ACTIVE,
    /** On hold (US-124): the step is kept, writes are refused, issued invoices can still be paid. */
    PAUSED,
    COMPLETED,
    CANCELLED
}

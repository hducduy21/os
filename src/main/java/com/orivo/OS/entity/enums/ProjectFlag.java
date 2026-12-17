package com.orivo.OS.entity.enums;

/**
 * Computed attention flag surfaced to admins on the project pipeline and dashboard.
 * Never persisted — derived from a project's current stage, due date, and payment state.
 *
 * @author Claude Code
 */
public enum ProjectFlag {

    /** Project is in stage CONFIRM (price/contract confirmation) before the build can proceed. */
    REVIEW,

    /** Past its due date and not yet handed over. */
    OVERDUE,

    /** Price has been quoted but no deposit has been paid yet. */
    UNPAID
}

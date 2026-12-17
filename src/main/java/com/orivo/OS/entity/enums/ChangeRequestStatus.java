package com.orivo.OS.entity.enums;

/**
 * Lifecycle status of a Change Request (SD-epic-4-change-request §3). {@code REJECTED} and {@code CANCELLED}
 * are final; only {@code ACTIVE} CRs accept actions.
 *
 * @author Claude Code
 */
public enum ChangeRequestStatus {
    /** Open: the CR moves through its stage/step lifecycle. */
    ACTIVE,
    /** Rejected by an admin before the first price was sent (final). */
    REJECTED,
    /** Withdrawn by the customer (final). */
    CANCELLED
}

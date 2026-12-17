package com.orivo.OS.entity.enums;

/**
 * Lifecycle status of a Change Request (SD-epic-4-change-request §3, §15). {@code REJECTED}, {@code CANCELLED}
 * and {@code COMPLETED} are final; only {@code ACTIVE} CRs accept actions.
 *
 * @author Claude Code
 */
public enum ChangeRequestStatus {
    /** Open: the CR moves through its stage/step lifecycle. */
    ACTIVE,
    /** Rejected by an admin before the first price was sent (final). */
    REJECTED,
    /** Withdrawn by the customer or cancelled by an admin at BUILD/HANDOVER (final). */
    CANCELLED,
    /** Marked completed by an admin at step HANDOVER (final, US-65). */
    COMPLETED
}

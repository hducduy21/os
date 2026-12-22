package com.orivo.OS.entity.enums;

/**
 * Lifecycle status of a project lead (SD-epic-10 §2). {@code CLAIMED} and {@code CANCELLED} are final.
 *
 * @author Claude Code
 */
public enum ProjectLeadStatus {
    /** Website lead not edited by an admin yet. */
    NEW,
    /** Admin-entered or admin-edited data, never shared. */
    DRAFT,
    /** A share link was created (it may be revoked or expired now, see {@link ProjectLeadLinkState}). */
    SHARED,
    /** Activated by a customer: the real project exists (final). */
    CLAIMED,
    /** Cancelled by an admin (final). */
    CANCELLED;

    /**
     * Whether no admin write is allowed any more.
     *
     * @return true for {@link #CLAIMED} and {@link #CANCELLED}
     */
    public boolean isClosed() {
        return this == CLAIMED || this == CANCELLED;
    }
}

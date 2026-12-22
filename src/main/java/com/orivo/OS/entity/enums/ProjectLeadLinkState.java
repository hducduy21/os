package com.orivo.OS.entity.enums;

/**
 * Computed state of a lead's share link (SD-epic-10 §2); never stored.
 *
 * @author Claude Code
 */
public enum ProjectLeadLinkState {
    /** No link was ever created. */
    NONE,
    /** The link works. */
    ACTIVE,
    /** The link passed its expiry; it works again after a renewal. */
    EXPIRED,
    /** The link was revoked, or the lead is cancelled. */
    REVOKED
}

package com.orivo.OS.entity.enums;

/**
 * Who receives a {@link NotificationType} (SD-epic-5 §3).
 *
 * @author Claude Code
 */
public enum NotificationAudience {
    /** The project owner (customer). */
    OWNER,
    /** Every ACTIVE admin (minus the acting admin where the event says so). */
    ADMINS
}

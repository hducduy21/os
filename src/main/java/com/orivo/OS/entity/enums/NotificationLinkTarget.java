package com.orivo.OS.entity.enums;

/**
 * Navigation target of a {@link NotificationType} in the client (SD-epic-5 §3 rules).
 *
 * @author Claude Code
 */
public enum NotificationLinkTarget {
    /** Customer project detail ({@code projectId}). */
    CUSTOMER_PROJECT,
    /** Customer payments page. */
    CUSTOMER_PAYMENTS,
    /** Admin project detail ({@code projectId}). */
    ADMIN_PROJECT,
    /** Admin payments page. */
    ADMIN_PAYMENTS,
    /** Customer Change Request detail ({@code projectId} + {@code params.changeRequestId}, epic-4). */
    CUSTOMER_CHANGE_REQUEST,
    /** Admin Change Request detail ({@code projectId} + {@code params.changeRequestId}, epic-4). */
    ADMIN_CHANGE_REQUEST
}

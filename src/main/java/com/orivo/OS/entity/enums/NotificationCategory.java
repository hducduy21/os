package com.orivo.OS.entity.enums;

/**
 * Preference category of a {@link NotificationType}: selects the toggle pair in {@code notification_preferences}
 * (SD-epic-5 §3).
 *
 * @author Claude Code
 */
public enum NotificationCategory {
    /** Project, price, contract and stage events: {@code stage_changes} / {@code stage_changes_email}. */
    STAGE_CHANGES,
    /** Invoice, payment and reminder events: {@code payment_receipts} / {@code payment_receipts_email}. */
    PAYMENT_RECEIPTS
}

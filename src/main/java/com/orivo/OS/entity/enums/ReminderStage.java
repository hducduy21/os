package com.orivo.OS.entity.enums;

/**
 * Invoice reminder stage (SD-epic-5 §4.3, §5.4), stored by name in {@code invoice_reminders.stage}. Each stage is
 * processed at most once per invoice; the stage only moves forward with time.
 *
 * @author Claude Code
 */
public enum ReminderStage {

    /** Due within 0..3 days (due today included). */
    DUE_SOON(NotificationType.INVOICE_DUE_SOON, null),
    /** 1 or 2 days overdue. */
    OVERDUE_1(NotificationType.INVOICE_OVERDUE, "1"),
    /** 3 to 6 days overdue. */
    OVERDUE_3(NotificationType.INVOICE_OVERDUE, "3"),
    /** 7 or more days overdue (last reminder). */
    OVERDUE_7(NotificationType.INVOICE_OVERDUE, "7");

    private final NotificationType notificationType;
    private final String dedupSuffix;

    ReminderStage(NotificationType notificationType, String dedupSuffix) {
        this.notificationType = notificationType;
        this.dedupSuffix = dedupSuffix;
    }

    /**
     * Returns the notification type published for this stage.
     *
     * @return {@code INVOICE_DUE_SOON} or {@code INVOICE_OVERDUE}
     * @author Claude Code
     */
    public NotificationType notificationType() {
        return notificationType;
    }

    /**
     * Returns the stage part of the notification dedup key ({@code INVOICE_OVERDUE:{invoiceId}:{1|3|7}}).
     *
     * @return {@code 1}, {@code 3}, {@code 7}, or null for {@link #DUE_SOON}
     * @author Claude Code
     */
    public String dedupSuffix() {
        return dedupSuffix;
    }
}

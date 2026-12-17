package com.orivo.OS.service;

import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationCategory;

/**
 * The preferences that apply to one recipient (SD-epic-5 §4.1): a stored row, or the defaults when the user has
 * none. In-app and email toggles are independent.
 *
 * @param stageChangesInApp    in-app toggle of {@link NotificationCategory#STAGE_CHANGES}
 * @param stageChangesEmail    email toggle of {@link NotificationCategory#STAGE_CHANGES}
 * @param paymentReceiptsInApp in-app toggle of {@link NotificationCategory#PAYMENT_RECEIPTS}
 * @param paymentReceiptsEmail email toggle of {@link NotificationCategory#PAYMENT_RECEIPTS}
 * @param language             language of stored notification text and emails, never null
 * @author Claude Code
 */
public record EffectiveNotificationPreferences(boolean stageChangesInApp, boolean stageChangesEmail,
                                               boolean paymentReceiptsInApp, boolean paymentReceiptsEmail,
                                               EmailLanguage language) {

    /** Defaults for a user without a preference row: every channel of both categories on, {@code vi}. */
    public static final EffectiveNotificationPreferences DEFAULTS = from(NotificationPreference.builder().build());

    /**
     * Normalises a null language to {@link EmailLanguage#DEFAULT}.
     */
    public EffectiveNotificationPreferences {
        language = language == null ? EmailLanguage.DEFAULT : language;
    }

    /**
     * Builds the effective preferences of a stored row.
     *
     * @param row the stored preferences
     * @return the effective preferences
     */
    public static EffectiveNotificationPreferences from(NotificationPreference row) {
        return new EffectiveNotificationPreferences(row.isStageChanges(), row.isStageChangesEmail(),
                row.isPaymentReceipts(), row.isPaymentReceiptsEmail(), row.getEmailLanguage());
    }

    /**
     * Whether an in-app notification of the category may be created.
     *
     * @param category the category of the notification type
     * @return true when the in-app toggle is on
     */
    public boolean allowsInApp(NotificationCategory category) {
        return category == NotificationCategory.PAYMENT_RECEIPTS ? paymentReceiptsInApp : stageChangesInApp;
    }

    /**
     * Whether an email of the category may be queued (used by the email channel, US-51).
     *
     * @param category the category of the notification type
     * @return true when the email toggle is on
     */
    public boolean allowsEmail(NotificationCategory category) {
        return category == NotificationCategory.PAYMENT_RECEIPTS ? paymentReceiptsEmail : stageChangesEmail;
    }
}

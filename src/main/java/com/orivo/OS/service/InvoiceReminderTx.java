package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ReminderStage;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Per-invoice transaction of the reminder job (US-54, SD-epic-5 §4.3): each invoice is handled in its own
 * transaction so one failure never affects the others.
 *
 * @author Claude Code
 */
public interface InvoiceReminderTx {

    /**
     * Re-reads the invoice and, when it is still remindable ({@link ReminderStagePolicy#isRemindable}) and the stage
     * was not processed yet, records the stage and publishes the reminder event (delivered after commit). The invoice status
     * is never changed.
     *
     * @param invoiceId the invoice id
     * @param stage     the stage computed by {@link ReminderStagePolicy}
     * @param today     today's business date (Asia/Ho_Chi_Minh)
     * @return true when a reminder was recorded and published; false when skipped
     */
    boolean remind(UUID invoiceId, ReminderStage stage, LocalDate today);
}

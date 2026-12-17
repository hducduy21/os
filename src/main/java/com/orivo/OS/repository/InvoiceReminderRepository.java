package com.orivo.OS.repository;

import com.orivo.OS.entity.InvoiceReminder;
import com.orivo.OS.entity.enums.ReminderStage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Repository of {@link InvoiceReminder} (US-54).
 *
 * @author Claude Code
 */
public interface InvoiceReminderRepository extends JpaRepository<InvoiceReminder, UUID> {

    /**
     * Whether the stage was already processed for the invoice.
     *
     * @param invoiceId the invoice id
     * @param stage     the reminder stage
     * @return true when a row exists
     */
    boolean existsByInvoiceIdAndStage(UUID invoiceId, ReminderStage stage);
}

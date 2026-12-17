package com.orivo.OS.service.impl;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.InvoiceReminder;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ReminderStage;
import com.orivo.OS.repository.InvoiceReminderRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.InvoiceReminderTx;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ReminderStagePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Default {@link InvoiceReminderTx} (US-54-BE-1, SD-epic-5 §4.3). {@code REQUIRES_NEW} per invoice; the stage row is
 * flushed before the event is published, so a concurrent run on another instance fails on the unique
 * {@code (invoice_id, stage)} key and rolls back without publishing. Logs ids only.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceReminderTxImpl implements InvoiceReminderTx {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceReminderRepository reminderRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean remind(UUID invoiceId, ReminderStage stage, LocalDate today) {
        log.info("remind - start: invoice={} stage={}", invoiceId, stage);
        Optional<Invoice> found = invoiceRepository.findWithProjectById(invoiceId);
        if (found.isEmpty() || !ReminderStagePolicy.isRemindable(found.get())) {
            log.info("remind - end: invoice={} stage={} skipped (no longer remindable)", invoiceId, stage);
            return false;
        }
        if (reminderRepository.existsByInvoiceIdAndStage(invoiceId, stage)) {
            log.info("remind - end: invoice={} stage={} skipped (already processed)", invoiceId, stage);
            return false;
        }
        Invoice invoice = found.get();
        Project project = invoice.getProject();
        reminderRepository.saveAndFlush(InvoiceReminder.builder()
                .invoiceId(invoiceId)
                .stage(stage)
                .businessDate(today)
                .createdAt(AppTime.nowUtc(clock))
                .build());
        LocalDate dueDate = LocalDate.ofInstant(AppTime.toInstant(invoice.getDueAt()), AppTime.BUSINESS_ZONE);
        long daysUntilDue = ReminderStagePolicy.daysUntilDue(dueDate, today);
        // delivered to the owner after commit (in-app + email per preferences); the invoice status is untouched
        eventPublisher.publishEvent(NotificationEvents.invoiceReminder(invoice, project, stage, daysUntilDue));
        log.info("remind - end: invoice={} stage={} recorded", invoiceId, stage);
        return true;
    }
}

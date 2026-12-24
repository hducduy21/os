package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ReminderStage;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.InvoiceReminderTx;
import com.orivo.OS.service.ReminderCandidate;
import com.orivo.OS.service.ReminderStagePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Daily invoice reminder job (US-54-BE-1, SD-epic-5 §4.3). Runs on {@code app.reminders.cron} (default
 * {@code 0 0 9 * * *}, zone fixed Asia/Ho_Chi_Minh; QA may use {@code 0 * * * * *}); disabled with
 * {@code app.reminders.enabled=false}. Candidates are PENDING invoices with a due date on ACTIVE projects (and
 * Change Request invoices of COMPLETED projects; never while PAUSED, US-124) due before the end of {@code today + 3}; for each, only the latest applicable stage is processed in its own transaction
 * ({@link InvoiceReminderTx}). One failing invoice never stops the others. Invoice statuses are never changed.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.reminders.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class InvoiceReminderJob {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceReminderTx reminderTx;
    private final Clock clock;

    /**
     * Scheduled entry point; never throws.
     *
     * @author Claude Code
     */
    @Scheduled(cron = "${app.reminders.cron:0 0 9 * * *}", zone = "Asia/Ho_Chi_Minh")
    public void run() {
        try {
            runFor(AppTime.businessToday(clock));
        } catch (RuntimeException e) {
            log.error("run - failed", e);
        }
    }

    /**
     * Processes every candidate for the given business date.
     *
     * @param today today's business date (Asia/Ho_Chi_Minh)
     * @return the number of reminders recorded
     * @author Claude Code
     */
    public int runFor(LocalDate today) {
        log.info("runFor - start: today={}", today);
        List<ReminderCandidate> candidates = invoiceRepository.findReminderCandidates(InvoiceStatus.PENDING,
                dueBefore(today));
        int reminded = 0;
        for (ReminderCandidate candidate : candidates) {
            if (processSafely(candidate, today)) {
                reminded++;
            }
        }
        log.info("runFor - end: today={} candidates={} reminded={}", today, candidates.size(), reminded);
        return reminded;
    }

    /**
     * Exclusive upper bound of {@code due_at}: the start of {@code today + 4} in Vietnam, as UTC wall time, so every
     * invoice due on or before {@code today + 3} (Vietnam date) is a candidate.
     *
     * @param today today's business date
     * @return the bound as stored UTC wall time
     * @author Claude Code
     */
    static LocalDateTime dueBefore(LocalDate today) {
        return AppTime.fromInstant(today.plusDays(ReminderStagePolicy.DUE_SOON_DAYS + 1L)
                .atStartOfDay(AppTime.BUSINESS_ZONE).toInstant());
    }

    private boolean processSafely(ReminderCandidate candidate, LocalDate today) {
        try {
            LocalDate dueDate = LocalDate.ofInstant(AppTime.toInstant(candidate.dueAt()), AppTime.BUSINESS_ZONE);
            Optional<ReminderStage> stage = ReminderStagePolicy.latestStage(dueDate, today);
            return stage.isPresent() && reminderTx.remind(candidate.invoiceId(), stage.get(), today);
        } catch (DataIntegrityViolationException e) {
            // another run/instance recorded the same stage first
            log.debug("processSafely - duplicate stage: invoice={}", candidate.invoiceId());
        } catch (RuntimeException e) {
            log.error("processSafely - failed: invoice={}", candidate.invoiceId(), e);
        }
        return false;
    }
}

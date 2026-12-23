package com.orivo.OS.service;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ReminderStage;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Pure stage computation of invoice reminders (US-54, SD-epic-5 §4.3). With {@code d = dueDate - today} (Vietnam
 * business dates): {@code 0 <= d <= 3} -> {@link ReminderStage#DUE_SOON}; with {@code o = -d} days overdue:
 * {@code 1 <= o < 3} -> {@link ReminderStage#OVERDUE_1}, {@code 3 <= o < 7} -> {@link ReminderStage#OVERDUE_3},
 * {@code o >= 7} -> {@link ReminderStage#OVERDUE_7}; {@code d > 3} -> none. Only the latest applicable stage is
 * returned, so missed runs or a first deployment send one reminder, never the backlog.
 *
 * @author Claude Code
 */
public final class ReminderStagePolicy {

    /** A due-soon reminder starts this many days before the due date. */
    public static final int DUE_SOON_DAYS = 3;

    private ReminderStagePolicy() {
    }

    /**
     * Returns the latest applicable stage.
     *
     * @param dueDate the invoice due date (Asia/Ho_Chi_Minh); null gives none
     * @param today   today's business date
     * @return the stage, or empty when no reminder applies yet
     * @author Claude Code
     */
    public static Optional<ReminderStage> latestStage(LocalDate dueDate, LocalDate today) {
        if (dueDate == null || today == null) {
            return Optional.empty();
        }
        long d = daysUntilDue(dueDate, today);
        if (d > DUE_SOON_DAYS) {
            return Optional.empty();
        }
        if (d >= 0) {
            return Optional.of(ReminderStage.DUE_SOON);
        }
        long overdue = -d;
        if (overdue >= 7) {
            return Optional.of(ReminderStage.OVERDUE_7);
        }
        if (overdue >= 3) {
            return Optional.of(ReminderStage.OVERDUE_3);
        }
        return Optional.of(ReminderStage.OVERDUE_1);
    }

    /**
     * Whether an invoice may (still) get a reminder: PENDING, with a due date, on an ACTIVE project, or a Change
     * Request invoice of a COMPLETED project, or a period invoice of a CANCELLED project, which stays payable (US-141);
     * never while the project is PAUSED (US-124, SD-epic-13 §3.6). Used by the job before recording a stage and by the
     * outbox send-time guard (US-54). Keep
     * {@code InvoiceRepository.findReminderCandidates} in step with this rule.
     *
     * @param invoice the invoice with its project; null gives false
     * @return true when remindable
     * @author Claude Code
     */
    public static boolean isRemindable(Invoice invoice) {
        if (invoice == null) {
            return false;
        }
        Project project = invoice.getProject();
        return invoice.getStatus() == InvoiceStatus.PENDING
                && invoice.getDueAt() != null
                && project != null
                && (project.getStatus() == ProjectStatus.ACTIVE
                || (project.getStatus() == ProjectStatus.COMPLETED
                && NotificationEvents.isChangeRequestInvoice(invoice))
                || (project.getStatus() == ProjectStatus.CANCELLED
                && invoice.getKind() == InvoiceKind.PERIOD));
    }

    /**
     * Days from {@code today} to the due date; negative when overdue.
     *
     * @param dueDate the due date
     * @param today   today's business date
     * @return {@code dueDate - today} in days
     * @author Claude Code
     */
    public static long daysUntilDue(LocalDate dueDate, LocalDate today) {
        return ChronoUnit.DAYS.between(today, dueDate);
    }
}

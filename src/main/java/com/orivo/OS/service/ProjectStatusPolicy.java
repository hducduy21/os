package com.orivo.OS.service;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectCompletionBlocker;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Project status rules (SD-epic-13 §3): pure and static. The server checks and the admin's {@code completion} view use
 * the same method, so the button and the action cannot disagree.
 *
 * @author Claude Code
 */
public final class ProjectStatusPolicy {

    /**
     * Statuses from which an admin may move a project to the key status (SD-epic-13 §3.1). COMPLETED is not listed:
     * it has more conditions ({@link #requireCompletable}).
     */
    private static final Map<ProjectStatus, Set<ProjectStatus>> ALLOWED_FROM = Map.of(
            ProjectStatus.PAUSED, EnumSet.of(ProjectStatus.ACTIVE),
            ProjectStatus.ACTIVE, EnumSet.of(ProjectStatus.PAUSED),
            ProjectStatus.CANCELLED, EnumSet.of(ProjectStatus.ACTIVE, ProjectStatus.PAUSED));

    private ProjectStatusPolicy() {
    }

    /**
     * Requires that the project may be moved to {@code next} (pause, resume, cancel).
     *
     * @param project the locked project
     * @param next    the wanted status
     * @throws AppException {@code INVALID_PROJECT_STATUS} from any other status, also for a double submit
     */
    public static void requireTransition(Project project, ProjectStatus next) {
        if (!ALLOWED_FROM.getOrDefault(next, Set.of()).contains(project.getStatus())) {
            throw new AppException(ErrorCode.INVALID_PROJECT_STATUS);
        }
    }

    /**
     * Requires a project that is not on hold. Every guard below applies this first.
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_PAUSED}
     */
    private static void requireNotPaused(Project project) {
        if (project.getStatus() == ProjectStatus.PAUSED) {
            throw new AppException(ErrorCode.PROJECT_PAUSED);
        }
    }

    /**
     * Requires a project that is not cancelled (assigning a lead, also while paused).
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_CANCELLED}
     */
    public static void requireNotCancelled(Project project) {
        if (project.getStatus() == ProjectStatus.CANCELLED) {
            throw new AppException(ErrorCode.PROJECT_CANCELLED);
        }
    }

    /**
     * Requires a project whose data can be changed, ACTIVE or COMPLETED: admin edits, links, references, progress and
     * every Change Request action.
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_PAUSED} or {@code PROJECT_CANCELLED}
     */
    public static void requireEditable(Project project) {
        requireNotPaused(project);
        requireNotCancelled(project);
    }

    /**
     * Requires an ACTIVE project: price, contract, stage and balance invoice.
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_PAUSED}, or {@code PROJECT_NOT_ACTIVE} for a finished project
     */
    public static void requireActive(Project project) {
        requireNotPaused(project);
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
    }

    /**
     * Finds the first reason why the project cannot be completed (US-123, SD-epic-13 §3.4): not ACTIVE, not at
     * HANDOVER, a balance is due but was not issued, a reported transfer is not confirmed (US-134), or a project
     * invoice is not PAID. Change Request invoices never block. A project without a price, or with nothing left to bill,
     * needs no balance invoice. A continuous project (US-141, SD-epic-17 §5) is completed at BUILD instead, has no
     * balance, ignores CANCELLED (voided) invoices and may have no invoice at all.
     *
     * @param project  the project
     * @param invoices the project's invoices
     * @return the blocker; empty when the project can be completed
     */
    public static Optional<ProjectCompletionBlocker> completionBlocker(Project project, List<Invoice> invoices) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            return Optional.of(ProjectCompletionBlocker.NOT_ACTIVE);
        }
        if (project.isContinuous()) {
            return continuousCompletionBlocker(project, invoices);
        }
        if (project.getStep() != ProjectStep.HANDOVER) {
            return Optional.of(ProjectCompletionBlocker.NOT_AT_HANDOVER);
        }
        ProjectBalance balance = ProjectBalance.of(project.getPrice(), invoices);
        if (balance.isDue() && !balance.issued()) {
            return Optional.of(ProjectCompletionBlocker.BALANCE_NOT_ISSUED);
        }
        return unpaidBlocker(invoices.stream()
                .filter(invoice -> !NotificationEvents.isChangeRequestInvoice(invoice))
                .map(Invoice::getStatus)
                .toList());
    }

    private static Optional<ProjectCompletionBlocker> continuousCompletionBlocker(Project project,
                                                                                  List<Invoice> invoices) {
        if (project.getStep() != ProjectStep.BUILD) {
            return Optional.of(ProjectCompletionBlocker.NOT_AT_BUILD);
        }
        return unpaidBlocker(invoices.stream()
                .map(Invoice::getStatus)
                .filter(status -> status != InvoiceStatus.CANCELLED)
                .toList());
    }

    private static Optional<ProjectCompletionBlocker> unpaidBlocker(List<InvoiceStatus> statuses) {
        if (statuses.contains(InvoiceStatus.AWAITING_CONFIRMATION)) {
            return Optional.of(ProjectCompletionBlocker.TRANSFER_NOT_CONFIRMED);
        }
        boolean allPaid = statuses.stream().allMatch(status -> status == InvoiceStatus.PAID);
        return allPaid ? Optional.empty() : Optional.of(ProjectCompletionBlocker.INVOICES_NOT_PAID);
    }

    /**
     * Requires a project that can be completed.
     *
     * @param project  the (locked) project
     * @param invoices the project's invoices, read under the lock
     * @throws AppException {@code PROJECT_PAUSED}, else the error of the first {@link ProjectCompletionBlocker}
     */
    public static void requireCompletable(Project project, List<Invoice> invoices) {
        requireNotPaused(project);
        completionBlocker(project, invoices).ifPresent(blocker -> {
            throw new AppException(blocker.getErrorCode());
        });
    }
}

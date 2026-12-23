package com.orivo.OS.service;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectCompletionBlocker;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.util.List;
import java.util.Optional;

/**
 * Project status rules (SD-epic-13 §3): pure and static. The server checks and the admin's {@code completion} view use
 * the same method, so the button and the action cannot disagree.
 *
 * @author Claude Code
 */
public final class ProjectStatusPolicy {

    private ProjectStatusPolicy() {
    }

    /**
     * Requires an ACTIVE project.
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_NOT_ACTIVE} for any other status
     */
    public static void requireActive(Project project) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
    }

    /**
     * Finds the first reason why the project cannot be completed (US-123, SD-epic-13 §3.4): not ACTIVE, not at
     * HANDOVER, a balance is due but was not issued, or a project invoice is not PAID. Change Request invoices never
     * block. A project without a price, or with nothing left to bill, needs no balance invoice.
     *
     * @param project  the project
     * @param invoices the project's invoices
     * @return the blocker; empty when the project can be completed
     */
    public static Optional<ProjectCompletionBlocker> completionBlocker(Project project, List<Invoice> invoices) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            return Optional.of(ProjectCompletionBlocker.NOT_ACTIVE);
        }
        if (project.getStep() != ProjectStep.HANDOVER) {
            return Optional.of(ProjectCompletionBlocker.NOT_AT_HANDOVER);
        }
        ProjectBalance balance = ProjectBalance.of(project.getPrice(), invoices);
        if (balance.isDue() && !balance.issued()) {
            return Optional.of(ProjectCompletionBlocker.BALANCE_NOT_ISSUED);
        }
        boolean allPaid = invoices.stream()
                .filter(invoice -> !NotificationEvents.isChangeRequestInvoice(invoice))
                .allMatch(invoice -> invoice.getStatus() == InvoiceStatus.PAID);
        return allPaid ? Optional.empty() : Optional.of(ProjectCompletionBlocker.INVOICES_NOT_PAID);
    }

    /**
     * Requires a project that can be completed.
     *
     * @param project  the (locked) project
     * @param invoices the project's invoices, read under the lock
     * @throws AppException the error of the first {@link ProjectCompletionBlocker}
     */
    public static void requireCompletable(Project project, List<Invoice> invoices) {
        completionBlocker(project, invoices).ifPresent(blocker -> {
            throw new AppException(blocker.getErrorCode());
        });
    }
}

package com.orivo.OS.service;

import com.orivo.OS.entity.Project;

import java.util.UUID;

/**
 * Issues the final balance invoice of a project (US-122, SD-epic-13 §3.3). At most one per project; Change Request
 * balances are separate ({@link ChangeRequestLifecycleService}).
 *
 * @author Claude Code
 */
public interface ProjectBalanceInvoiceService {

    /**
     * Issues the balance invoice when the project moves to HANDOVER. Does nothing when there is no price, nothing is
     * due or the invoice exists, so the move always succeeds. Joins the caller's transaction, which must hold the
     * project row lock.
     *
     * @param project the locked project
     */
    void issueAtHandover(Project project);

    /**
     * Issues the balance invoice of an ACTIVE project that is already at HANDOVER ("Issue balance invoice").
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code BALANCE_INVOICE_EXISTS}, {@code PROJECT_PRICE_MISSING} or
     *         {@code NO_BALANCE_DUE}, checked in this order; nothing is changed
     */
    void issue(UUID projectId, UUID adminId);
}

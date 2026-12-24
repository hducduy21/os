package com.orivo.OS.service;

import java.util.UUID;

/**
 * Admin actions that change the status of a project (SD-epic-13 §3.1). The only place that writes
 * {@code projects.status}; the step never changes.
 *
 * @author Claude Code
 */
public interface ProjectLifecycleService {

    /**
     * Completes an ACTIVE project at HANDOVER whose own invoices are all paid (US-123). Open Change Requests and their
     * invoices do not block. A double submit is rejected, so the owner is notified once.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_PAUSED},
     *         {@code INVALID_PROJECT_STATUS}, {@code INVALID_STEP}, {@code FINAL_BALANCE_NOT_ISSUED},
     *         {@code TRANSFER_NOT_CONFIRMED} (US-134) or {@code PROJECT_INVOICES_NOT_PAID}, checked in this
     *         order; nothing is changed
     */
    void complete(UUID projectId, UUID adminId);

    /**
     * Pauses an ACTIVE project at any step (US-124). Writes are then refused with {@code PROJECT_PAUSED}; issued
     * invoices can still be paid and no reminders are sent.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @param reason    the raw reason, shown to the customer; trimmed, 1..1000 code points
     * @throws com.orivo.OS.exception.FieldValidationException {@code fieldErrors.reason}, checked before the lock
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND} or {@code INVALID_PROJECT_STATUS}
     */
    void pause(UUID projectId, UUID adminId, String reason);

    /**
     * Resumes a PAUSED project at the same step (US-124). Invoice due dates are unchanged.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @param reason    the raw reason, shown to the customer; trimmed, 1..1000 code points
     * @throws com.orivo.OS.exception.FieldValidationException {@code fieldErrors.reason}, checked before the lock
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND} or {@code INVALID_PROJECT_STATUS}
     */
    void resume(UUID projectId, UUID adminId, String reason);

    /**
     * Cancels an ACTIVE or PAUSED project at any step (US-125, SD-epic-13 §3.5); final. In the same transaction every
     * unpaid project and Change Request invoice becomes CANCELLED; paid invoices, paid amounts and Change Request
     * statuses are unchanged. Open PayOS links are cancelled after commit, best effort.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @param reason    the raw reason, shown to the customer; trimmed, 1..1000 code points
     * @throws com.orivo.OS.exception.FieldValidationException {@code fieldErrors.reason}, checked before the lock
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND} or {@code INVALID_PROJECT_STATUS}
     */
    void cancel(UUID projectId, UUID adminId, String reason);
}

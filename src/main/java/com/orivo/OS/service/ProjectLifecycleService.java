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
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code INVALID_PROJECT_STATUS},
     *         {@code INVALID_STEP}, {@code FINAL_BALANCE_NOT_ISSUED} or {@code PROJECT_INVOICES_NOT_PAID}, checked in
     *         this order; nothing is changed
     */
    void complete(UUID projectId, UUID adminId);
}

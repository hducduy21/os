package com.orivo.OS.service;

import java.util.UUID;

/**
 * Change Request actions after the appendix signature (US-65, SD-epic-4-change-request §15): admin advance to
 * handover, completion with the balance invoice, and admin cancel. Each action runs in one transaction (default
 * propagation, so the controller's re-read on the open-in-view {@code EntityManager} sees the new state), starts
 * with {@link ChangeRequestGuard#lockForAdmin} (CR row lock, frozen project, closed CR) and then applies its own
 * step guard. The project's step, status and price are never written.
 *
 * @author Claude Code
 */
public interface ChangeRequestLifecycleService {

    /** Maximum admin cancel reason length in code points, after trimming. */
    int CANCEL_REASON_MAX = 1000;

    /**
     * Moves a CR from step {@code BUILD} to {@code HANDOVER} (ADMIN); activity "CR-0n moved to handover"; the owner
     * is notified in-app ({@code CR_HANDOVER}).
     *
     * @param crId    the CR id
     * @param adminId the acting admin
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_CANCELLED},
     *                                           {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP},
     *                                           {@code UNAUTHORIZED} (admin gone)
     */
    void advance(UUID crId, UUID adminId);

    /**
     * Completes a CR at step {@code HANDOVER} (ADMIN): status {@code COMPLETED}, {@code completed_at}; step stays
     * {@code HANDOVER}. When price - deposit > 0, one {@code FINAL_BALANCE} invoice is issued (PENDING, due
     * {@link InvoiceTerms#BALANCE_DUE_DAYS} days from now, in-app {@code INVOICE_CREATED}); activity
     * "CR-0n completed"; the owner is notified in-app ({@code CR_COMPLETED}).
     *
     * @param crId    the CR id
     * @param adminId the acting admin
     * @throws com.orivo.OS.exception.AppException guard and step errors as for {@link #advance}
     */
    void complete(UUID crId, UUID adminId);

    /**
     * Cancels a CR at step {@code BUILD} or {@code HANDOVER} (ADMIN): status {@code CANCELLED} with the trimmed
     * reason, the admin and the time; step unchanged; existing invoices untouched; activity "CR-0n cancelled by
     * Orivo" (never the reason); the owner is notified in-app ({@code CR_CANCELLED}). The reason is validated before
     * anything is loaded.
     *
     * @param crId      the CR id
     * @param adminId   the acting admin
     * @param rawReason the reason as sent
     * @throws com.orivo.OS.exception.FieldValidationException {@code VALIDATION_ERROR} ({@code fieldErrors.reason})
     *                                                        for a blank or too long reason
     * @throws com.orivo.OS.exception.AppException             guard and step errors as for {@link #advance}
     */
    void cancel(UUID crId, UUID adminId, String rawReason);
}

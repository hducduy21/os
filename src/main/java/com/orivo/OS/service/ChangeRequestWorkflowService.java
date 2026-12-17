package com.orivo.OS.service;

import java.util.UUID;

/**
 * Change Request workflow actions before pricing (US-25, SD-epic-4-change-request §3): admin start analysis and
 * reject, owner withdraw. Each action runs in one transaction (default propagation, so the caller's re-read on the
 * open-in-view {@code EntityManager} sees the new state), starts with {@link ChangeRequestGuard} (CR row lock,
 * owner, frozen project, closed CR) and then applies its own step guard. The project is never changed.
 *
 * @author Claude Code
 */
public interface ChangeRequestWorkflowService {

    /** Reason stored when the owner withdraws a CR. */
    String WITHDRAWN_BY_CUSTOMER = "Withdrawn by customer";

    /** Maximum rejection reason length in code points, after trimming. */
    int REJECTION_REASON_MAX = 1000;

    /**
     * Starts the analysis of a CR (ADMIN): step {@code REQUIREMENT_ANALYSIS} -> {@code CONFIRM_PRICE_ESTIMATING},
     * stage CONFIRM; activity "CR-0n analysis started".
     *
     * @param crId    the CR id
     * @param adminId the acting admin
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_CANCELLED},
     *                                           {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP},
     *                                           {@code UNAUTHORIZED} (admin gone)
     */
    void startAnalysis(UUID crId, UUID adminId);

    /**
     * Rejects a CR whose first price has not been sent (ADMIN): step must be {@code REQUIREMENT_ANALYSIS} or
     * {@code CONFIRM_PRICE_ESTIMATING} (else {@code INVALID_STEP}); status REJECTED with the trimmed reason, the
     * admin and the time; step unchanged; activity "CR-0n rejected" (no reason); the owner is notified in-app
     * ({@code CR_REJECTED}). The reason is validated before anything is loaded.
     *
     * @param crId      the CR id
     * @param adminId   the acting admin
     * @param rawReason the reason as sent
     * @throws com.orivo.OS.exception.FieldValidationException {@code VALIDATION_ERROR} ({@code fieldErrors.reason})
     *                                                        for a blank or too long reason
     * @throws com.orivo.OS.exception.AppException             guard and step errors as for {@link #startAnalysis}
     */
    void reject(UUID crId, UUID adminId, String rawReason);

    /**
     * Withdraws a CR (owner): allowed at every step before signing (not {@code BUILD}/{@code HANDOVER}/deprecated
     * {@code CONFIRM_CONTRACT_SIGNED}, else {@code INVALID_STEP}, US-67);
     * status CANCELLED, {@code cancel_reason} {@value #WITHDRAWN_BY_CUSTOMER}, {@code cancelled_at}; step
     * unchanged; activity "CR-0n withdrawn by customer"; no notification. Attachments and appendix are kept.
     *
     * @param crId    the CR id
     * @param ownerId the calling customer
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *                                           {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED},
     *                                           {@code INVALID_STEP}
     */
    void withdraw(UUID crId, UUID ownerId);
}

package com.fis.OS.service;

import com.fis.OS.dto.request.CustomerSignRequest;

import java.util.UUID;

/**
 * Signing of a Change Request appendix (SD-epic-4-change-request §4.3): customer sign (US-28). Facade without a
 * transaction (customer sign, US-28; identity verification, US-29): request validators run first (nothing loaded on a validation error), then
 * {@link ChangeRequestSigningTx} (default propagation).
 *
 * @author Claude Code
 */
public interface ChangeRequestSigningService {

    /**
     * Signs the CR appendix as the project owner: signature PNG at {@code cus_sign_place}, place of signing at
     * {@code sign_place}, step -> {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}, ACTIVE admins notified.
     * No {@code SIGNER_INFO_REQUIRED}: the signer is reused from the project contract.
     *
     * @param crId    the CR ID
     * @param actorId the calling customer
     * @param request signature image, agreement flag, place of signing
     * @throws com.fis.OS.exception.AppException {@code INVALID_SIGNATURE}, {@code INVALID_SIGN_PLACE},
     *         {@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_CANCELLED},
     *         {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP}, {@code APPENDIX_NOT_FOUND},
     *         {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID crId, UUID actorId, CustomerSignRequest request);

    /**
     * Records that FIS verified the owner's identity outside the system (US-29, one idempotent button like the
     * project contract, decision 2026-12-16): step unchanged, no note, no notification, no email.
     *
     * @param crId    the CR ID
     * @param adminId the verifying admin
     * @return true when recorded now, false when already verified (first time and verifier kept)
     * @throws com.fis.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_CANCELLED},
     *         {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP}, {@code UNAUTHORIZED} (admin gone)
     */
    boolean verifyIdentity(UUID crId, UUID adminId);
}

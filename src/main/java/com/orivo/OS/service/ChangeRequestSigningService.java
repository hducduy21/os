package com.orivo.OS.service;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;

import java.util.UUID;

/**
 * Signing of a Change Request appendix (SD-epic-4-change-request §4.3). Facade without a
 * transaction (identity verification, US-117; customer sign, US-28; Orivo sign, US-30): request validators run first
 * (nothing loaded on a validation error), then
 * {@link ChangeRequestSigningTx} (default propagation).
 *
 * @author Claude Code
 */
public interface ChangeRequestSigningService {

    /**
     * Signs the CR appendix as the project owner: signature PNG at {@code cus_sign_place}, place of signing at
     * {@code sign_place}, step -> {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, ACTIVE admins notified. Needs
     * an identity verified for this appendix.
     * No {@code SIGNER_INFO_REQUIRED}: the signer is reused from the project contract.
     *
     * @param crId    the CR ID
     * @param actorId the calling customer
     * @param request signature image, agreement flag, place of signing
     * @throws com.orivo.OS.exception.AppException {@code INVALID_SIGNATURE}, {@code INVALID_SIGN_PLACE},
     *         {@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_CANCELLED},
     *         {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP}, {@code APPENDIX_NOT_FOUND},
     *         {@code IDENTITY_NOT_VERIFIED}, {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID crId, UUID actorId, CustomerSignRequest request);

    /**
     * Records how Orivo verified the owner's identity outside the system, before the owner signs this appendix
     * (US-117). The request is validated first (all field errors at once, nothing loaded), then
     * {@link ChangeRequestSigningTx#verifyIdentity}. The contract's verification never counts for an appendix.
     *
     * @param crId    the CR ID
     * @param adminId the verifying admin
     * @param request method, note and the appendix revision on screen
     * @return true when recorded now, false when already verified (first time and verifier kept)
     * @throws com.orivo.OS.exception.AppException {@code VALIDATION_ERROR}, {@code CHANGE_REQUEST_NOT_FOUND},
     *         {@code PROJECT_PAUSED}, {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED},
     *         {@code DOCUMENT_CHANGED}, {@code INVALID_STEP}, {@code UNAUTHORIZED} (admin gone)
     */
    boolean verifyIdentity(UUID crId, UUID adminId, IdentityVerificationRequest request);

    /**
     * Signs the CR appendix for Orivo (US-30): the signature image is validated first
     * ({@link SignatureImageValidator}, nothing loaded on error), then {@link ChangeRequestSigningTx#orivoSign} moves
     * the CR to step {@code BUILD} (US-67) and issues the deposit invoice when the deposit is > 0.
     *
     * @param crId    the CR ID
     * @param adminId the signing admin
     * @param request the signature image; null is treated as a missing image
     * @throws com.orivo.OS.exception.AppException {@code INVALID_SIGNATURE}, {@code CHANGE_REQUEST_NOT_FOUND},
     *         {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP},
     *         {@code IDENTITY_NOT_VERIFIED}, {@code APPENDIX_NOT_FOUND}, {@code UNAUTHORIZED},
     *         {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code CONTRACT_SIGNING_FAILED}
     */
    void orivoSign(UUID crId, UUID adminId, OrivoSignRequest request);
}

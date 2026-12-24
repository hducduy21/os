package com.orivo.OS.service;

import java.util.UUID;

/**
 * Locked contract signing transactions (SD-epic-3 §5.3, §20.2). A separate bean from {@link ContractService} so the
 * transaction boundary is applied through the Spring proxy (no self-invocation). Also Orivo sign (US-23).
 *
 * @author Claude Code
 */
public interface ContractSigningTx {

    /** Placeholder token of the customer's signature image. */
    String CUSTOMER_SIGN_TOKEN = "cus_sign_place";
    /** Placeholder token of the place of signing. */
    String SIGN_PLACE_TOKEN = "sign_place";
    /** Placeholder token of the Orivo signature image (US-23). */
    String ORIVO_SIGN_TOKEN = "orivo_sign_place";

    /**
     * Applies the owner's signature in one transaction (US-21; joins a caller's transaction if any, the facade has none). Order: lock the project row
     * ({@code refresh(PESSIMISTIC_WRITE)}), guards (owner, ACTIVE, step
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}, record with file, {@code signer_info_submitted_at} set, identity
     * verified; all in {@link ContractSignGuard}), the emailed code locked and checked again (US-119), then
     * {@link SignedPdfStore#signAt} on the PDF the code was issued for (PNG at {@value #CUSTOMER_SIGN_TOKEN}, place at
     * {@value #SIGN_PLACE_TOKEN}, stored under a new key), then {@code contracts.file_key}/{@code sign_place},
     * {@code projects.customer_signed_at}, step {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, the code consumed, one
     * {@code signature_evidence} row, an activity entry and one
     * "Customer signed" notification per admin. Any failure leaves the current PDF and the DB unchanged.
     *
     * @param projectId the project ID
     * @param actorId   the calling user's ID; must be the project owner
     * @param png       the validated signature PNG
     * @param signPlace the validated place of signing
     * @param otpCode   the emailed code, already accepted by {@link SignCodeService#verifyForContract}
     * @param client    address and device for the evidence
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code CONTRACT_NOT_FOUND},
     *         {@code SIGNER_INFO_REQUIRED}, {@code IDENTITY_NOT_VERIFIED} (also while the admin's verification is
     *         pending), {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID}, {@code DOCUMENT_CHANGED} (the stored PDF is
     *         not the one the code was issued for), {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code INVALID_SIGN_PLACE}, {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID projectId, UUID actorId, byte[] png, String signPlace, String otpCode, ClientInfo client);

    /**
     * Records that an admin verified the customer's identity outside the system, before the customer signs (US-116,
     * SD-epic-3 §24.2; default propagation like {@link #customerSign}). Order under the project lock: ACTIVE, signer
     * info submitted, {@code documentRevision} equals {@code contracts.revision}, already verified -> nothing written
     * (first record kept), step {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}. Then
     * {@code identity_verified_at/_by}, method and note, step {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}, an
     * activity entry (no method, no note) and {@code IDENTITY_VERIFIED} to the owner. A contract signed before US-116
     * moves to {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} without a notification.
     *
     * @param projectId the project ID
     * @param adminId   the verifying admin's ID
     * @param input     the validated method, note and document revision
     * @return {@code true} if the verification was recorded now, {@code false} if it already existed
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_PAUSED},
     *         {@code PROJECT_NOT_ACTIVE}, {@code SIGNER_INFO_REQUIRED}, {@code DOCUMENT_CHANGED},
     *         {@code INVALID_STEP}, {@code UNAUTHORIZED} (admin account gone)
     */
    boolean verifyIdentity(UUID projectId, UUID adminId, IdentityVerificationInput input);

    /**
     * Applies the Orivo (admin) signature and completes contract signing in one transaction (US-23, SD-epic-3 §22.3;
     * default propagation like {@link #customerSign}). Order: lock the project row, ACTIVE, step
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, or {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} for a
     * contract signed before US-116 (a second submit finds {@code BUILD} -> {@code INVALID_STEP}), identity verified
     * (else {@code IDENTITY_NOT_VERIFIED}), customer signed, record with file, then {@link SignedPdfStore#signAt} (PNG
     * at {@value #ORIVO_SIGN_TOKEN}, no text, stored under a new key), then {@code contracts.file_key},
     * {@code projects.orivo_signed_by/_at} (UTC), step {@code BUILD} via
     * {@link ProjectStateMachine#completeContractSigning}, an activity entry and {@code CONTRACT_SIGNED} to the owner.
     * Any failure leaves the current PDF and the DB unchanged.
     *
     * @param projectId the project ID
     * @param adminId   the signing admin's ID
     * @param png       the validated signature PNG
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code IDENTITY_NOT_VERIFIED}, {@code CONTRACT_NOT_FOUND},
     *         {@code UNAUTHORIZED} (admin account gone), {@code SIGN_PLACEHOLDER_NOT_FOUND},
     *         {@code CONTRACT_SIGNING_FAILED}
     */
    void orivoSign(UUID projectId, UUID adminId, byte[] png);
}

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
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}, record with file, {@code signer_info_submitted_at} set), then
     * {@link SignedPdfStore#signAt(String, SignOverlay)} (PNG at {@value #CUSTOMER_SIGN_TOKEN}, place at
     * {@value #SIGN_PLACE_TOKEN}, one overwrite of the same key), then {@code contracts.sign_place},
     * {@code projects.customer_signed_at}, step {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}, an activity
     * entry and one "Customer signed" notification per admin. Any failure before the overwrite leaves PDF and DB
     * unchanged.
     *
     * @param projectId the project ID
     * @param actorId   the calling user's ID; must be the project owner
     * @param png       the validated signature PNG
     * @param signPlace the validated place of signing
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code CONTRACT_NOT_FOUND},
     *         {@code SIGNER_INFO_REQUIRED}, {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code INVALID_SIGN_PLACE},
     *         {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID projectId, UUID actorId, byte[] png, String signPlace);

    /**
     * Records that an admin verified the customer's identity outside the system (US-22, SD-epic-3 §22.6; default
     * propagation like {@link #customerSign}). Order: lock the project row ({@code refresh(PESSIMISTIC_WRITE)}),
     * ACTIVE, step {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}; an existing verification is kept unchanged
     * (idempotent, no write, first time kept); otherwise the admin is loaded and {@code identity_verified_at} (UTC) /
     * {@code identity_verified_by} are set and an activity entry is recorded. No step change, no note/result/cancel
     * write, no notification or email.
     *
     * @param projectId the project ID
     * @param adminId   the verifying admin's ID
     * @return {@code true} if the verification was recorded now, {@code false} if it already existed
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code UNAUTHORIZED} (admin account gone)
     */
    boolean verifyIdentity(UUID projectId, UUID adminId);

    /**
     * Applies the Orivo (admin) signature and completes contract signing in one transaction (US-23, SD-epic-3 §22.3;
     * default propagation like {@link #customerSign}). Order: lock the project row, ACTIVE, step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} (a second submit finds {@code CONFIRM_CONTRACT_SIGNED}
     * -> {@code INVALID_STEP}), the customer's identity verified by an admin ({@code identity_verified_at}, else
     * {@code IDENTITY_NOT_VERIFIED}), record with file,
     * then {@link SignedPdfStore#signAt(String, SignOverlay)} (PNG at {@value #ORIVO_SIGN_TOKEN}, no text, one overwrite
     * of the same key), then {@code projects.orivo_signed_by/_at} (UTC), step {@code CONFIRM_CONTRACT_SIGNED} + stage
     * BUILD via {@link ProjectStateMachine#completeContractSigning} and an activity entry. No regeneration,
     * {@code contracts.sign_place} untouched, no notification. Any failure before the overwrite leaves PDF and DB
     * unchanged.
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

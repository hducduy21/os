package com.fis.OS.service;

import java.util.UUID;

/**
 * Locked contract signing transactions (SD-epic-3 §5.3, §20.2). A separate bean from {@link ContractService} so the
 * transaction boundary is applied through the Spring proxy (no self-invocation). FIS sign (US-23) belongs here too.
 *
 * @author Claude Code
 */
public interface ContractSigningTx {

    /** Placeholder token of the customer's signature image. */
    String CUSTOMER_SIGN_TOKEN = "cus_sign_place";
    /** Placeholder token of the place of signing. */
    String SIGN_PLACE_TOKEN = "sign_place";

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
     * @throws com.fis.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code CONTRACT_NOT_FOUND},
     *         {@code SIGNER_INFO_REQUIRED}, {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code INVALID_SIGN_PLACE},
     *         {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID projectId, UUID actorId, byte[] png, String signPlace);
}

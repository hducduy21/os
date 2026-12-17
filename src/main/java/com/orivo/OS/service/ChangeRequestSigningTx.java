package com.orivo.OS.service;

import java.util.UUID;

/**
 * Transactional part of the CR appendix signing (SD-epic-4 §4.3). Default propagation on purpose (as
 * {@link ContractSigningTx}): it runs on the request's open-in-view {@code EntityManager}, so the CR refreshed under
 * the lock is the instance the controller's detail re-read returns. Order inside each call: CR lock -> guards ->
 * PDF overlay (one overwrite) -> DB writes.
 *
 * @author Claude Code
 */
public interface ChangeRequestSigningTx {

    /**
     * Customer sign (US-28): {@link ChangeRequestGuard#lockForOwner} -> step
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} (else {@code INVALID_STEP}) -> {@code appendix_file_key} (else
     * 404 {@code APPENDIX_NOT_FOUND}) -> {@link SignedPdfStore#signAt} (PNG at {@code cus_sign_place}, place at
     * {@code sign_place}; nothing written before) -> {@code sign_place}, {@code customer_signed_at} -> step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} -> activity -> {@code ADMIN_CR_CUSTOMER_SIGNED} event.
     *
     * @param crId      the CR ID
     * @param ownerId   the calling customer
     * @param png       the validated signature PNG
     * @param signPlace the validated place of signing
     */
    void customerSign(UUID crId, UUID ownerId, byte[] png, String signPlace);

    /**
     * Identity verification by Orivo (US-29): {@link ChangeRequestGuard#lockForAdmin} -> step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} (else {@code INVALID_STEP}; after Orivo sign the step is
     * SIGNED) -> already verified: no write, returns false (the row lock serialises double clicks) -> admin loaded
     * (gone -> 401 {@code UNAUTHORIZED}) -> {@code identity_verified_at}/{@code identity_verified_by} -> activity.
     * No step change, no notification.
     *
     * @param crId    the CR ID
     * @param adminId the verifying admin
     * @return true when recorded now, false when already verified
     */
    boolean verifyIdentity(UUID crId, UUID adminId);

    /**
     * Orivo sign (US-30, SD-epic-4 §4.3): {@link ChangeRequestGuard#lockForAdmin} (a withdrawn CR ->
     * {@code CHANGE_REQUEST_CLOSED}) -> step {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} (else
     * {@code INVALID_STEP}, covers a double submit) -> {@code identity_verified_at} set (else 400
     * {@code IDENTITY_NOT_VERIFIED}, nothing changed) -> {@code appendix_file_key} (else 404
     * {@code APPENDIX_NOT_FOUND}) -> admin loaded (gone -> 401 {@code UNAUTHORIZED}) -> {@link SignedPdfStore#signAt}
     * (PNG at {@code orivo_sign_place}; nothing written before) -> {@code orivo_signed_by}/{@code orivo_signed_at} ->
     * {@link ProjectStateMachine#completeContractSigning} (CR step {@code CONFIRM_CONTRACT_SIGNED}, CR stage BUILD;
     * the project is untouched) -> deposit > 0: one PENDING DEPOSIT invoice of the deposit amount linked to the CR,
     * due in {@link InvoiceTerms#DEPOSIT_DUE_DAYS} days, {@code INVOICE_CREATED} in-app only -> activity.
     *
     * @param crId    the CR ID
     * @param adminId the signing admin
     * @param png     the validated signature PNG
     */
    void orivoSign(UUID crId, UUID adminId, byte[] png);
}

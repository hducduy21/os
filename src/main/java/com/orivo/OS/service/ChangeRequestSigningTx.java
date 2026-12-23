package com.orivo.OS.service;

import java.util.UUID;

/**
 * Transactional part of the CR appendix signing (SD-epic-4 §4.3). Default propagation on purpose (as
 * {@link ContractSigningTx}): it runs on the request's open-in-view {@code EntityManager}, so the CR refreshed under
 * the lock is the instance the controller's detail re-read returns. Order inside each call: CR lock -> guards ->
 * signed PDF under a new key -> DB writes.
 *
 * @author Claude Code
 */
public interface ChangeRequestSigningTx {

    /**
     * Customer sign (US-28): {@link ChangeRequestGuard#lockForOwner} -> {@link AppendixSignGuard} ({@code INVALID_STEP},
     * {@code APPENDIX_NOT_FOUND}, {@code IDENTITY_NOT_VERIFIED}, nothing changed) -> the emailed code checked again and
     * locked (US-120: {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID}) ->
     * {@link SignedPdfStore#signAt} on exactly the PDF the code was issued for (else {@code DOCUMENT_CHANGED}; PNG at {@code cus_sign_place}, place at
     * {@code sign_place}; nothing written before) -> {@code sign_place}, {@code customer_signed_at} -> step
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} -> code consumed and evidence stored -> activity -> {@code ADMIN_CR_CUSTOMER_SIGNED} event.
     *
     * @param crId      the CR ID
     * @param ownerId   the calling customer
     * @param png       the validated signature PNG
     * @param signPlace the validated place of signing
     * @param otpCode   the emailed code, already accepted by {@link SignCodeService#verifyForAppendix}
     * @param client    where the request came from (evidence)
     */
    void customerSign(UUID crId, UUID ownerId, byte[] png, String signPlace, String otpCode, ClientInfo client);

    /**
     * Identity verification by Orivo before the customer signs (US-117, SD-epic-4 §16):
     * {@link ChangeRequestGuard#lockForAdmin} -> {@code documentRevision} equals {@code appendix_revision} (else 409
     * {@code DOCUMENT_CHANGED}) -> already verified: no write, returns false (the row lock serialises double clicks)
     * -> step {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} (else {@code INVALID_STEP}) -> admin loaded (gone
     * -> 401 {@code UNAUTHORIZED}) -> time, verifier, method, note -> step
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} -> activity (never the method or note) ->
     * {@code CR_IDENTITY_VERIFIED} to the owner. An appendix the customer signed before US-117 moves to
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} instead, without a notification.
     *
     * @param crId    the CR ID
     * @param adminId the verifying admin
     * @param input   validated method, note and document revision
     * @return true when recorded now, false when already verified
     */
    boolean verifyIdentity(UUID crId, UUID adminId, IdentityVerificationInput input);

    /**
     * Orivo sign (US-30, SD-epic-4 §4.3): {@link ChangeRequestGuard#lockForAdmin} (a withdrawn CR ->
     * {@code CHANGE_REQUEST_CLOSED}) -> step {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, or
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} for an appendix signed before US-117 (else
     * {@code INVALID_STEP}, covers a double submit) -> {@code identity_verified_at} set (else 400
     * {@code IDENTITY_NOT_VERIFIED}, nothing changed) -> signed by the customer (else
     * {@code INVALID_STEP}) -> {@code appendix_file_key} (else 404
     * {@code APPENDIX_NOT_FOUND}) -> admin loaded (gone -> 401 {@code UNAUTHORIZED}) -> {@link SignedPdfStore#signAt}
     * (PNG at {@code orivo_sign_place}; nothing written before) -> {@code orivo_signed_by}/{@code orivo_signed_at} ->
     * {@link ProjectStateMachine#completeContractSigning} (CR step {@code BUILD}, US-67;
     * the project is untouched) -> deposit > 0: one PENDING DEPOSIT invoice of the deposit amount linked to the CR,
     * due in {@link InvoiceTerms#DEPOSIT_DUE_DAYS} days, {@code INVOICE_CREATED} in-app only -> activity.
     *
     * @param crId    the CR ID
     * @param adminId the signing admin
     * @param png     the validated signature PNG
     */
    void orivoSign(UUID crId, UUID adminId, byte[] png);
}

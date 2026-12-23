package com.orivo.OS.service;

import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.SignCodeInvalidException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Emailed signing codes (US-119, US-120, SD-epic-3 §24.4): a facade without a transaction of its own over {@link SigningCodeTx} and
 * {@link SignCodeMailer}. No transaction and no database connection is held while the email is sent; the request paths are
 * therefore excluded from open-in-view ({@code OpenInViewConfig}).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignCodeService {

    /** Request field of the code. */
    public static final String OTP_CODE_FIELD = "otpCode";

    private final SigningCodeTx signingCodeTx;
    private final SignCodeMailer mailer;
    private final StorageService storageService;

    /**
     * Emails a new code for the current contract PDF to the owner's account email; the previous code becomes void.
     *
     * @param projectId the project ID
     * @param actorId   the calling user's ID
     * @param clientIp  {@code request.getRemoteAddr()}
     * @return masked address and times
     * @throws AppException the errors of {@link ContractSignGuard}, {@code PROJECT_NOT_FOUND}, {@code SIGN_CODE_COOLDOWN},
     *                      {@code TOO_MANY_REQUESTS}, {@code MAIL_NOT_AVAILABLE}, {@code DOCUMENT_CHANGED},
     *                      {@code SIGN_CODE_SEND_FAILED}, {@code SIGN_CODE_VOID} (voided while being sent)
     */
    public SignCodeResponse sendForContract(UUID projectId, UUID actorId, String clientIp) {
        log.info("sendForContract - start: project={}", projectId);
        SigningDocument document = signingCodeTx.openContract(projectId, actorId);
        signingCodeTx.requireCooldownOver(document, actorId);
        mailer.requireAvailable();
        String sha256 = Sha256.hex(readPdf(document));
        SignCodeResponse response = send(signingCodeTx.issueForContract(document, actorId, sha256, clientIp));
        log.info("sendForContract - end: project={}", projectId);
        return response;
    }

    /**
     * Emails a new code for the current CR appendix PDF, as {@link #sendForContract}. The email is sent although CR
     * notifications are in-app only: it is a security message (SD-epic-4 §16.2).
     *
     * @param crId     the CR ID
     * @param actorId  the calling user's ID
     * @param clientIp {@code request.getRemoteAddr()}
     * @return masked address and times
     * @throws AppException the errors of {@link SigningCodeTx#openAppendix}, else as {@link #sendForContract}
     */
    public SignCodeResponse sendForAppendix(UUID crId, UUID actorId, String clientIp) {
        log.info("sendForAppendix - start: cr={}", crId);
        SigningDocument document = signingCodeTx.openAppendix(crId, actorId);
        signingCodeTx.requireCooldownOver(document, actorId);
        mailer.requireAvailable();
        String sha256 = Sha256.hex(readPdf(document));
        SignCodeResponse response = send(signingCodeTx.issueForAppendix(document, actorId, sha256, clientIp));
        log.info("sendForAppendix - end: cr={}", crId);
        return response;
    }

    /**
     * Checks that a code was sent and has the right form; nothing is loaded.
     *
     * @param code the raw request value
     * @return the code
     * @throws FieldValidationException {@code VALIDATION_ERROR} with {@code fieldErrors.otpCode}
     */
    public static String requireWellFormed(String code) {
        String value = code == null ? "" : code.strip();
        if (value.isEmpty()) {
            throw new FieldValidationException(OTP_CODE_FIELD, "must not be blank");
        }
        if (!SignCodes.isWellFormed(value)) {
            throw new FieldValidationException(OTP_CODE_FIELD, "must be 6 digits");
        }
        return value;
    }

    /**
     * Checks the entered code for the contract before the signing transaction. The guards run first, so a blocked
     * request does not use up a try; a wrong try is committed on its own.
     *
     * @param projectId the project ID
     * @param actorId   the calling user's ID
     * @param code      the well-formed code
     * @throws AppException the errors of {@link ContractSignGuard}, {@code SIGN_CODE_INVALID} (with the tries left),
     *                      {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID}
     */
    public void verifyForContract(UUID projectId, UUID actorId, String code) {
        verify(signingCodeTx.openContract(projectId, actorId), actorId, code);
    }

    /**
     * Checks the entered code for a CR appendix before the signing transaction, as {@link #verifyForContract}. A code
     * of the contract or of another CR is never found here ({@code SIGN_CODE_VOID}, or a wrong try when a code of this
     * appendix is open).
     *
     * @param crId    the CR ID
     * @param actorId the calling user's ID
     * @param code    the well-formed code
     * @throws AppException the errors of {@link SigningCodeTx#openAppendix}, {@code SIGN_CODE_INVALID},
     *                      {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID}
     */
    public void verifyForAppendix(UUID crId, UUID actorId, String code) {
        verify(signingCodeTx.openAppendix(crId, actorId), actorId, code);
    }

    private void verify(SigningDocument document, UUID actorId, String code) {
        SigningCodeTx.CodeCheck check = signingCodeTx.check(document, actorId, code);
        if (check.error() == ErrorCode.SIGN_CODE_INVALID) {
            throw new SignCodeInvalidException(check.attemptsLeft());
        }
        if (check.error() != null) {
            throw new AppException(check.error());
        }
    }

    /**
     * Handles a signing transaction that found another PDF than the one the code was issued for: voids the code.
     *
     * @param documentId the Change Request id of an appendix, or the project id of the contract
     * @param cause      the {@code DOCUMENT_CHANGED} error
     * @return the error for the client, {@code SIGN_CODE_VOID}
     */
    public AppException documentChanged(UUID documentId, AppException cause) {
        signingCodeTx.voidAfterDocumentChange(documentId);
        return new AppException(ErrorCode.SIGN_CODE_VOID, cause);
    }

    private SignCodeResponse send(IssuedSignCode issued) {
        if (!mailer.send(issued)) {
            signingCodeTx.markSendFailed(issued.otpId());
            throw new AppException(ErrorCode.SIGN_CODE_SEND_FAILED);
        }
        if (!signingCodeTx.markSent(issued.otpId())) {
            log.warn("send - code voided while it was being sent: otp={}", issued.otpId());
            throw new AppException(ErrorCode.SIGN_CODE_VOID);
        }
        return new SignCodeResponse(ContactMasker.email(issued.email()), AppTime.toInstant(issued.expiresAt()),
                AppTime.toInstant(issued.resendAvailableAt()));
    }

    private byte[] readPdf(SigningDocument document) {
        try {
            return storageService.getObject(document.fileKey()).content();
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("readPdf - object missing in storage for {}", document);
                throw new AppException(document.changeRequestId() == null ? ErrorCode.CONTRACT_NOT_FOUND
                        : ErrorCode.APPENDIX_NOT_FOUND, e);
            }
            throw e;
        }
    }
}

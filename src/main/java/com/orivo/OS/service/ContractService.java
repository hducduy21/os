package com.orivo.OS.service;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.entity.SignerInfo;

import java.util.UUID;

/**
 * Contract lifecycle of a project (SD-epic-3-contract-signing): generation now, signing later.
 *
 * @author Claude Code
 */
public interface ContractService {

    /**
     * Generates the contract PDF of a project (no transaction of its own): read-only precheck (ACTIVE,
     * step {@code CONFIRM_PRICE_CONFIRMED}/{@code CONFIRM_CONTRACT_GENERATING}, or legacy
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} with no record or a record without file), then
     * {@link ContractRecordService#ensureFor(UUID)} (record + number, reused on retry), then
     * {@link ContractGenerationTx#generateLocked(UUID)}: renders, uploads to a new private key
     * ({@link StorageKeys#projectContract(UUID)}), sets {@code contracts.file_key}, {@code revision},
     * {@code sign_date}, {@code generated_at}, moves the step to {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}
     * and notifies the owner only on that transition. A failure rolls the generation transaction back
     * (step stays, record and number kept for the retry). {@code projects.contract_file_key} is no longer written.
     *
     * @param projectId the project ID
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code INVALID_CONTRACT_TYPE}, {@code CONTRACT_TEMPLATE_MISSING},
     *         {@code CONTRACT_GENERATION_FAILED}
     */
    void generate(UUID projectId);

    /**
     * Loads the generated contract PDF of a project from the private bucket (US-38, {@code GET
     * /api/projects/{id}/contract}). Access (owner or ADMIN) is checked by the caller. The storage key is never
     * returned.
     *
     * @param projectId the project ID
     * @return the PDF bytes and a file name derived from the contract number
     * @throws com.orivo.OS.exception.AppException {@code CONTRACT_NOT_FOUND} when there is no record, the record has
     *         no file yet, or the object is missing in storage
     */
    ContractFile getContractPdf(UUID projectId);

    /**
     * Regenerates the contract with the signer information of the project owner (US-38, SD-epic-3 §5.2):
     * delegates to {@link ContractGenerationTx#regenerate(UUID, UUID, SignerInfo)}.
     *
     * @param projectId  the project ID
     * @param actorId    the ID of the calling user (must be the project owner)
     * @param signerInfo the validated, trimmed signer information ({@code updatedAt} is set here)
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code CONTRACT_NOT_FOUND},
     *         {@code CONTRACT_TEMPLATE_MISSING}, {@code CONTRACT_GENERATION_FAILED}
     */
    void regenerate(UUID projectId, UUID actorId, SignerInfo signerInfo);

    /**
     * Applies the owner's signature and place of signing to the contract (US-21, SD-epic-3 §5.3, §20.2). The request
     * is validated first ({@link CustomerSignValidator} and the form of {@code otpCode}, nothing loaded or changed on
     * error), then {@link SignCodeService#verifyForContract} checks the emailed code (a wrong try is counted in its own
     * transaction, US-119), then {@link ContractSigningTx#customerSign} runs the locked transaction.
     *
     * @param projectId the project ID
     * @param actorId   the ID of the calling user (must be the project owner)
     * @param request   the signature request with the emailed code
     * @param client    address and device for the signature evidence
     * @throws com.orivo.OS.exception.AppException {@code INVALID_SIGNATURE}, {@code INVALID_SIGN_PLACE},
     *         {@code VALIDATION_ERROR} ({@code otpCode}), {@code SIGN_CODE_INVALID}, {@code SIGN_CODE_EXPIRED},
     *         {@code SIGN_CODE_VOID}, {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP},
     *         {@code CONTRACT_NOT_FOUND}, {@code SIGNER_INFO_REQUIRED}, {@code IDENTITY_NOT_VERIFIED},
     *         {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code CONTRACT_SIGNING_FAILED}
     */
    void customerSign(UUID projectId, UUID actorId, CustomerSignRequest request, ClientInfo client);

    /**
     * Emails the owner a code that confirms the signature of the current contract PDF (US-119, SD-epic-3 §24.4).
     *
     * @param projectId the project ID
     * @param actorId   the ID of the calling user (must be the project owner)
     * @param clientIp  {@code request.getRemoteAddr()}, for the hourly limit
     * @return masked address, expiry and resend time
     * @throws com.orivo.OS.exception.AppException see {@link SignCodeService#sendForContract}
     */
    SignCodeResponse requestSignCode(UUID projectId, UUID actorId, String clientIp);

    /**
     * Applies the Orivo (admin) signature and completes contract signing (US-23, SD-epic-3 §22.3). The image is
     * validated first ({@link SignatureImageValidator}, nothing loaded or changed on error), then
     * {@link ContractSigningTx#orivoSign(UUID, UUID, byte[])} runs the locked transaction (step
     * {@code BUILD}, US-67).
     *
     * @param projectId the project ID
     * @param adminId   the ID of the signing admin
     * @param request   the signature request; null counts as a missing image
     * @throws com.orivo.OS.exception.AppException {@code INVALID_SIGNATURE}, {@code PROJECT_NOT_FOUND},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code IDENTITY_NOT_VERIFIED},
     *         {@code CONTRACT_NOT_FOUND}, {@code SIGN_PLACEHOLDER_NOT_FOUND}, {@code CONTRACT_SIGNING_FAILED}
     */
    void orivoSign(UUID projectId, UUID adminId, OrivoSignRequest request);

    /**
     * Records that an admin verified the customer's identity outside the system (US-116, SD-epic-3 §24.2). The request
     * is validated first ({@link IdentityVerificationInput#from}, nothing loaded on error), then
     * {@link ContractSigningTx#verifyIdentity} runs the locked transaction; the first verification is kept.
     *
     * @param projectId the project ID
     * @param adminId   the ID of the verifying admin
     * @param request   method, note and document revision
     * @throws com.orivo.OS.exception.AppException {@code VALIDATION_ERROR} with {@code fieldErrors},
     *         {@code PROJECT_NOT_FOUND}, {@code PROJECT_PAUSED}, {@code PROJECT_NOT_ACTIVE},
     *         {@code SIGNER_INFO_REQUIRED}, {@code DOCUMENT_CHANGED}, {@code INVALID_STEP}, {@code UNAUTHORIZED}
     */
    void verifyIdentity(UUID projectId, UUID adminId, IdentityVerificationRequest request);

    /**
     * Contract PDF content for an inline/attachment response.
     *
     * @param content  the PDF bytes
     * @param fileName the suggested file name, e.g. {@code FP-2026-0001.pdf}
     */
    record ContractFile(byte[] content, String fileName) {
    }
}

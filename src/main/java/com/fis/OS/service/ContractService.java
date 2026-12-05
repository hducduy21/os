package com.fis.OS.service;

import com.fis.OS.entity.SignerInfo;

import java.util.UUID;

/**
 * Contract lifecycle of a project (SD-epic-3-contract-signing): generation now, signing later.
 *
 * @author Claude Code
 */
public interface ContractService {

    /**
     * R2 key pattern of the single contract PDF of a project (private bucket). Mirrors
     * {@link StorageKeys#projectContract(UUID)}, which is the single source of the key.
     */
    String CONTRACT_KEY_PATTERN = StorageKeys.PROJECT_PREFIX + "%s/contract/" + StorageKeys.CONTRACT_FILE_NAME;

    /**
     * Generates the contract PDF of a project (no transaction of its own): read-only precheck (ACTIVE,
     * step {@code CONFIRM_PRICE_CONFIRMED}/{@code CONFIRM_CONTRACT_GENERATING}, or legacy
     * {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} with no record or a record without file), then
     * {@link ContractRecordService#ensureFor(UUID)} (record + number, reused on retry), then
     * {@link ContractGenerationTx#generateLocked(UUID)}: renders, uploads to the private key
     * {@code project/{projectId}/contract/contract.pdf} (overwrite), sets {@code contracts.file_key},
     * {@code sign_date}, {@code generated_at}, moves the step to {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}
     * and notifies the owner only on that transition. A failure rolls the generation transaction back
     * (step stays, record and number kept for the retry). {@code projects.contract_file_key} is no longer written.
     *
     * @param projectId the project ID
     * @throws com.fis.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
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
     * @throws com.fis.OS.exception.AppException {@code CONTRACT_NOT_FOUND} when there is no record, the record has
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
     * @throws com.fis.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     *         {@code PROJECT_NOT_ACTIVE}, {@code INVALID_STEP}, {@code CONTRACT_NOT_FOUND},
     *         {@code CONTRACT_TEMPLATE_MISSING}, {@code CONTRACT_GENERATION_FAILED}
     */
    void regenerate(UUID projectId, UUID actorId, SignerInfo signerInfo);

    /**
     * Contract PDF content for an inline/attachment response.
     *
     * @param content  the PDF bytes
     * @param fileName the suggested file name, e.g. {@code FP-2026-0001.pdf}
     */
    record ContractFile(byte[] content, String fileName) {
    }

    /**
     * Builds the private R2 key of a project's contract PDF.
     *
     * @param projectId the project ID
     * @return {@code project/{projectId}/contract/contract.pdf}
     */
    static String contractKey(UUID projectId) {
        return StorageKeys.projectContract(projectId);
    }
}

package com.fis.OS.service;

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
     * Generates the contract PDF of a project in its own transaction: locks the project row,
     * requires status ACTIVE and step {@code CONFIRM_PRICE_CONFIRMED} or {@code CONFIRM_CONTRACT_GENERATING},
     * renders the template, uploads it to the private R2 key {@code project/{projectId}/contract/contract.pdf}
     * (overwriting), stores the key, moves the step to {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN}
     * and notifies the owner. Any failure rolls the generation transaction back, so the step stays
     * where it was (the admin retry can run again; the same key is overwritten).
     *
     * @param projectId the project ID
     * @throws com.fis.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code CONTRACT_TEMPLATE_MISSING}, {@code CONTRACT_GENERATION_FAILED}
     */
    void generate(UUID projectId);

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

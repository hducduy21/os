package com.orivo.OS.service;

import com.orivo.OS.dto.response.ContractDocumentResponse;

import java.util.List;
import java.util.UUID;

/**
 * Lists the contract documents of a project for the Contract tab (US-61, SD-epic-6 §4).
 *
 * @author Claude Code
 */
public interface ContractDocumentService {

    /**
     * Lists the main contract (when its record has a file) first, then every CR appendix that has been generated
     * (any CR status) by CR number ascending, each with its derived status. Access is checked by the caller.
     *
     * @param projectId the project id
     * @return the documents, empty when none
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}
     */
    List<ContractDocumentResponse> list(UUID projectId);
}

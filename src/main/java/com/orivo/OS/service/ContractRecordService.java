package com.orivo.OS.service;

import com.orivo.OS.entity.Contract;

import java.util.UUID;

/**
 * Creates and finds the single contract record of a project (SD-epic-3 §9.2).
 *
 * @author Claude Code
 */
public interface ContractRecordService {

    /**
     * Returns the contract record of a project, creating it (with a newly allocated number) if it does not
     * exist yet. Runs in its own short transaction ({@code REQUIRES_NEW}) and takes no project row lock, so
     * it must be called before the generation transaction locks the project. If a concurrent call for the
     * same project wins the insert ({@code uk_contracts_project}), the winner's record is re-read and
     * returned (the loser's counter increment rolls back).
     *
     * @param projectId the project ID
     * @return the existing or newly created record
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code INVALID_CONTRACT_TYPE}
     */
    Contract ensureFor(UUID projectId);
}

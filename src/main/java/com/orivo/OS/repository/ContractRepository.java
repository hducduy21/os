package com.orivo.OS.repository;

import com.orivo.OS.entity.Contract;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Contract} records (one per project).
 *
 * @author Claude Code
 */
public interface ContractRepository extends JpaRepository<Contract, UUID> {

    /**
     * Finds the contract record of a project.
     *
     * @param projectId the project ID
     * @return the record, if one was created
     */
    Optional<Contract> findByProjectId(UUID projectId);
}

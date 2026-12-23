package com.orivo.OS.repository;

import com.orivo.OS.entity.Contract;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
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

    /**
     * Finds the ACTIVE projects whose contract was generated before US-116 (revision 0) with signer information and is
     * not signed (US-118): the owner must confirm the information again.
     *
     * @return the project ids, possibly empty
     */
    @Query("""
            select p.id from Contract c join Project p on p.id = c.projectId
            where p.status = com.orivo.OS.entity.enums.ProjectStatus.ACTIVE
              and p.step = com.orivo.OS.entity.enums.ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN
              and p.customerSignedAt is null and p.identityVerifiedAt is null
              and c.revision = 0 and c.fileKey is not null and c.signerInfoSubmittedAt is not null
            order by c.contractNumber
            """)
    List<UUID> findProjectIdsToConfirmAgain();
}

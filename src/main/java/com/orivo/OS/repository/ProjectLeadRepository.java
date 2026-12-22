package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectLead;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for {@link ProjectLead} (SD-epic-10 §7).
 *
 * @author Claude Code
 */
public interface ProjectLeadRepository extends JpaRepository<ProjectLead, UUID>, JpaSpecificationExecutor<ProjectLead> {

    /**
     * Finds the lead a verified share token points to.
     *
     * @param linkId the link id returned by {@code LeadLinkTokens.verify}
     * @return the lead, or empty when the link was replaced or never existed
     */
    Optional<ProjectLead> findByLinkId(UUID linkId);
}

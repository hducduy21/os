package com.fis.OS.repository;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.Proposal;
import com.fis.OS.entity.enums.ProposalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repository for {@link Proposal} persistence operations.
 *
 * @author Claude Code
 */
public interface ProposalRepository extends JpaRepository<Proposal, Long> {

    /**
     * Finds all proposals for a project ordered by version descending (latest first).
     *
     * @param project the project
     * @return list of proposals newest version first
     */
    List<Proposal> findByProjectOrderByVersionDesc(Project project);

    /**
     * Finds all proposals for a project that have the given status.
     *
     * @param project the project
     * @param status  the desired proposal status
     * @return list of matching proposals
     */
    List<Proposal> findByProjectAndStatus(Project project, ProposalStatus status);
}

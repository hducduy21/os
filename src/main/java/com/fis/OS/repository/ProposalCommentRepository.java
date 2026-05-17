package com.fis.OS.repository;

import com.fis.OS.entity.Proposal;
import com.fis.OS.entity.ProposalComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repository for {@link ProposalComment} persistence operations.
 *
 * @author Claude Code
 */
public interface ProposalCommentRepository extends JpaRepository<ProposalComment, Long> {

    /**
     * Finds all comments on a proposal ordered by creation time ascending.
     *
     * @param proposal the proposal
     * @return list of comments oldest first
     */
    List<ProposalComment> findByProposalOrderByCreatedAtAsc(Proposal proposal);
}

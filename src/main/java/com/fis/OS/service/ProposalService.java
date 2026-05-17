package com.fis.OS.service;

import com.fis.OS.dto.request.AddCommentRequest;
import com.fis.OS.dto.request.CreateProposalRequest;
import com.fis.OS.dto.request.ProposalDecisionRequest;
import com.fis.OS.dto.response.ProposalCommentResponse;
import com.fis.OS.dto.response.ProposalResponse;

import java.util.List;

/**
 * Service interface for managing project proposals and their review workflow.
 *
 * @author Claude Code
 */
public interface ProposalService {

    /**
     * Returns all proposals for a given project ordered by version descending.
     *
     * @param projectId the project ID
     * @return list of proposal responses
     */
    List<ProposalResponse> getProposalsForProject(Long projectId);

    /**
     * Returns a specific proposal by its ID within a project.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return the proposal response
     */
    ProposalResponse getProposalById(Long projectId, Long proposalId);

    /**
     * Creates a new proposal for the given project (admin only).
     *
     * @param projectId the project ID
     * @param request   proposal details
     * @return the created proposal response
     */
    ProposalResponse createProposal(Long projectId, CreateProposalRequest request);

    /**
     * Records a customer's approval or revision request on a proposal (customer only).
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the decision (approve or revise) with optional comment
     * @return the updated proposal response
     */
    ProposalResponse submitDecision(Long projectId, Long proposalId, ProposalDecisionRequest request);

    /**
     * Returns all comments on a proposal ordered by creation time ascending.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return list of comment responses
     */
    List<ProposalCommentResponse> getComments(Long projectId, Long proposalId);

    /**
     * Adds a comment to a proposal on behalf of the current user.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the comment text
     * @return the created comment response
     */
    ProposalCommentResponse addComment(Long projectId, Long proposalId, AddCommentRequest request);
}

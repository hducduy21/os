package com.fis.OS.controller;

import com.fis.OS.dto.request.AddCommentRequest;
import com.fis.OS.dto.request.CreateProposalRequest;
import com.fis.OS.dto.request.ProposalDecisionRequest;
import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.ProposalCommentResponse;
import com.fis.OS.dto.response.ProposalResponse;
import com.fis.OS.service.ProposalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for managing project proposals and their review workflow.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/projects/{projectId}/proposals")
@RequiredArgsConstructor
@Slf4j
public class ProposalController {

    private final ProposalService proposalService;

    /**
     * Returns all proposals for the given project.
     *
     * @param projectId the project ID
     * @return list of proposal responses wrapped in ApiResponse
     */
    @GetMapping
    @PreAuthorize("@resourceAccess.canAccessProject(#projectId, authentication)")
    public ResponseEntity<ApiResponse<List<ProposalResponse>>> getProposals(
            @PathVariable UUID projectId) {
        log.info("getProposals - start");
        List<ProposalResponse> proposals = proposalService.getProposalsForProject(projectId);
        log.info("getProposals - end");
        return ResponseEntity.ok(ApiResponse.success(proposals, "Proposals retrieved successfully"));
    }

    /**
     * Creates a new proposal for the given project (admin only).
     *
     * @param projectId the project ID
     * @param request   proposal details
     * @return the created proposal wrapped in ApiResponse with 201 status
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ProposalResponse>> createProposal(
            @PathVariable UUID projectId,
            @RequestBody CreateProposalRequest request) {
        log.info("createProposal - start");
        ProposalResponse proposal = proposalService.createProposal(projectId, request);
        log.info("createProposal - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(proposal, "Proposal created successfully"));
    }

    /**
     * Returns a specific proposal by ID within the given project.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return the proposal response wrapped in ApiResponse
     */
    @GetMapping("/{proposalId}")
    @PreAuthorize("@resourceAccess.canAccessProposal(#projectId, #proposalId, authentication)")
    public ResponseEntity<ApiResponse<ProposalResponse>> getProposal(
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId) {
        log.info("getProposal - start");
        ProposalResponse proposal = proposalService.getProposalById(projectId, proposalId);
        log.info("getProposal - end");
        return ResponseEntity.ok(ApiResponse.success(proposal, "Proposal retrieved successfully"));
    }

    /**
     * Submits a customer's decision (approve or revise) on a proposal (customer only).
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the decision with optional comment
     * @return the updated proposal wrapped in ApiResponse
     */
    @PostMapping("/{proposalId}/decision")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProposal(#projectId, #proposalId, authentication)")
    public ResponseEntity<ApiResponse<ProposalResponse>> submitDecision(
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @RequestBody ProposalDecisionRequest request) {
        log.info("submitDecision - start");
        ProposalResponse proposal = proposalService.submitDecision(projectId, proposalId, request);
        log.info("submitDecision - end");
        return ResponseEntity.ok(ApiResponse.success(proposal, "Decision submitted successfully"));
    }

    /**
     * Returns all comments on a specific proposal.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return list of comment responses wrapped in ApiResponse
     */
    @GetMapping("/{proposalId}/comments")
    @PreAuthorize("@resourceAccess.canAccessProposal(#projectId, #proposalId, authentication)")
    public ResponseEntity<ApiResponse<List<ProposalCommentResponse>>> getComments(
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId) {
        log.info("getComments - start");
        List<ProposalCommentResponse> comments = proposalService.getComments(projectId, proposalId);
        log.info("getComments - end");
        return ResponseEntity.ok(ApiResponse.success(comments, "Comments retrieved successfully"));
    }

    /**
     * Adds a comment to a proposal.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the comment text
     * @return the created comment wrapped in ApiResponse with 201 status
     */
    @PostMapping("/{proposalId}/comments")
    @PreAuthorize("@resourceAccess.canAccessProposal(#projectId, #proposalId, authentication)")
    public ResponseEntity<ApiResponse<ProposalCommentResponse>> addComment(
            @PathVariable UUID projectId,
            @PathVariable UUID proposalId,
            @RequestBody AddCommentRequest request) {
        log.info("addComment - start");
        ProposalCommentResponse comment = proposalService.addComment(projectId, proposalId, request);
        log.info("addComment - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(comment, "Comment added successfully"));
    }
}

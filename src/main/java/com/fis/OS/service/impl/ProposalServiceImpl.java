package com.fis.OS.service.impl;

import com.fis.OS.dto.request.AddCommentRequest;
import com.fis.OS.dto.request.CreateProposalRequest;
import com.fis.OS.dto.request.ProposalDecisionRequest;
import com.fis.OS.dto.response.ProposalCommentResponse;
import com.fis.OS.dto.response.ProposalResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.ProposalStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.ProposalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Implementation of {@link ProposalService} for managing project proposals and review workflow.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProposalServiceImpl implements ProposalService {

    private final ProposalRepository proposalRepository;
    private final ProposalCommentRepository proposalCommentRepository;
    private final ProjectRepository projectRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final UserRepository userRepository;

    /**
     * Returns all proposals for a given project ordered by version descending.
     *
     * @param projectId the project ID
     * @return list of proposal responses
     */
    @Override
    public List<ProposalResponse> getProposalsForProject(UUID projectId) {
        log.info("getProposalsForProject - start");
        Project project = findProjectById(projectId);
        List<ProposalResponse> result = proposalRepository
                .findByProjectOrderByVersionDesc(project)
                .stream()
                .map(this::toResponse)
                .toList();
        log.info("getProposalsForProject - end");
        return result;
    }

    /**
     * Returns a specific proposal by its ID within a project.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return the proposal response
     */
    @Override
    public ProposalResponse getProposalById(UUID projectId, UUID proposalId) {
        log.info("getProposalById - start");
        findProjectById(projectId);
        Proposal proposal = findProposalById(proposalId);
        ProposalResponse response = toResponse(proposal);
        log.info("getProposalById - end");
        return response;
    }

    /**
     * Creates a new proposal for the given project (admin only).
     *
     * @param projectId the project ID
     * @param request   proposal details
     * @return the created proposal response
     */
    @Override
    @Transactional
    public ProposalResponse createProposal(UUID projectId, CreateProposalRequest request) {
        log.info("createProposal - start");
        User admin = getCurrentUser();
        Project project = findProjectById(projectId);
        int nextVersion = proposalRepository.findByProjectOrderByVersionDesc(project)
                .stream()
                .findFirst()
                .map(p -> p.getVersion() + 1)
                .orElse(1);
        Proposal proposal = Proposal.builder()
                .project(project)
                .version(nextVersion)
                .uploadedBy(admin)
                .status(ProposalStatus.PENDING_REVIEW)
                .note(request.getNote())
                .previewUrl(request.getPreviewUrl())
                .build();
        Proposal saved = proposalRepository.save(proposal);
        logActivity(project, admin, "Proposal v" + nextVersion + " uploaded");
        log.info("createProposal - end");
        return toResponse(saved);
    }

    /**
     * Records a customer's approval or revision request on a proposal (customer only).
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the decision (approve or revise) with optional comment
     * @return the updated proposal response
     */
    @Override
    @Transactional
    public ProposalResponse submitDecision(UUID projectId, UUID proposalId, ProposalDecisionRequest request) {
        log.info("submitDecision - start");
        User customer = getCurrentUser();
        findProjectById(projectId);
        Proposal proposal = findProposalById(proposalId);
        ProposalStatus newStatus = "approve".equalsIgnoreCase(request.getDecision())
                ? ProposalStatus.APPROVED
                : ProposalStatus.REVISION_REQUESTED;
        proposal.setStatus(newStatus);
        Proposal saved = proposalRepository.save(proposal);
        if (request.getComment() != null && !request.getComment().isBlank()) {
            ProposalComment comment = ProposalComment.builder()
                    .proposal(saved)
                    .author(customer)
                    .text(request.getComment())
                    .build();
            proposalCommentRepository.save(comment);
        }
        logActivity(proposal.getProject(), customer, "Proposal v" + proposal.getVersion()
                + " " + newStatus.name().toLowerCase().replace("_", " "));
        log.info("submitDecision - end");
        return toResponse(saved);
    }

    /**
     * Returns all comments on a proposal ordered by creation time ascending.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @return list of comment responses
     */
    @Override
    public List<ProposalCommentResponse> getComments(UUID projectId, UUID proposalId) {
        log.info("getComments - start");
        findProjectById(projectId);
        Proposal proposal = findProposalById(proposalId);
        List<ProposalCommentResponse> result = proposalCommentRepository
                .findByProposalOrderByCreatedAtAsc(proposal)
                .stream()
                .map(this::toCommentResponse)
                .toList();
        log.info("getComments - end");
        return result;
    }

    /**
     * Adds a comment to a proposal on behalf of the current user.
     *
     * @param projectId  the project ID
     * @param proposalId the proposal ID
     * @param request    the comment text
     * @return the created comment response
     */
    @Override
    @Transactional
    public ProposalCommentResponse addComment(UUID projectId, UUID proposalId, AddCommentRequest request) {
        log.info("addComment - start");
        User user = getCurrentUser();
        findProjectById(projectId);
        Proposal proposal = findProposalById(proposalId);
        ProposalComment comment = ProposalComment.builder()
                .proposal(proposal)
                .author(user)
                .text(request.getText())
                .build();
        ProposalComment saved = proposalCommentRepository.save(comment);
        log.info("addComment - end");
        return toCommentResponse(saved);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private Project findProjectById(UUID id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
    }

    private Proposal findProposalById(UUID id) {
        return proposalRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROPOSAL_NOT_FOUND));
    }

    private void logActivity(Project project, User actor, String action) {
        ProjectActivity activity = ProjectActivity.builder()
                .project(project)
                .actor(actor)
                .action(action)
                .build();
        projectActivityRepository.save(activity);
    }

    private ProposalResponse toResponse(Proposal proposal) {
        return ProposalResponse.builder()
                .id(proposal.getId())
                .version(proposal.getVersion())
                .status(proposal.getStatus())
                .previewUrl(proposal.getPreviewUrl())
                .note(proposal.getNote())
                .uploadedByName(proposal.getUploadedBy().getFullName())
                .createdAt(proposal.getCreatedAt())
                .build();
    }

    private ProposalCommentResponse toCommentResponse(ProposalComment comment) {
        return ProposalCommentResponse.builder()
                .id(comment.getId())
                .authorName(comment.getAuthor().getFullName())
                .authorRole(comment.getAuthor().getRole().name())
                .text(comment.getText())
                .createdAt(comment.getCreatedAt())
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}

package com.fis.OS.service;

import com.fis.OS.dto.request.AddCommentRequest;
import com.fis.OS.dto.request.CreateProposalRequest;
import com.fis.OS.dto.request.ProposalDecisionRequest;
import com.fis.OS.dto.response.ProposalCommentResponse;
import com.fis.OS.dto.response.ProposalResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.impl.ProposalServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProposalServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProposalServiceImplTest {

    @Mock
    private ProposalRepository proposalRepository;
    @Mock
    private ProposalCommentRepository proposalCommentRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProposalServiceImpl proposalService;

    private static final String EMAIL = "user@example.com";
    private User user;
    private Project project;

    @BeforeEach
    void setUp() {
        user = buildUser(1L, EMAIL, Role.CUSTOMER);
        project = buildProject(1L);
        var auth = new UsernamePasswordAuthenticationToken(EMAIL, null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // -------------------------------------------------------------------------
    // getProposalsForProject
    // -------------------------------------------------------------------------

    @Test
    void getProposalsForProject_returnsListOrderedByVersionDesc() {
        Proposal p1 = buildProposal(1L, 1, ProposalStatus.REVISION_REQUESTED);
        Proposal p2 = buildProposal(2L, 2, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(List.of(p2, p1));

        List<ProposalResponse> result = proposalService.getProposalsForProject(1L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getVersion()).isEqualTo(2);
        assertThat(result.get(1).getVersion()).isEqualTo(1);
    }

    @Test
    void getProposalsForProject_noProposals_returnsEmptyList() {
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());

        List<ProposalResponse> result = proposalService.getProposalsForProject(1L);

        assertThat(result).isEmpty();
    }

    @Test
    void getProposalsForProject_projectNotFound_throwsProjectNotFound() {
        when(projectRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalsForProject(99L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // getProposalById
    // -------------------------------------------------------------------------

    @Test
    void getProposalById_exists_returnsProposal() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));

        ProposalResponse result = proposalService.getProposalById(1L, 5L);

        assertThat(result.getId()).isEqualTo(5L);
        assertThat(result.getStatus()).isEqualTo(ProposalStatus.PENDING_REVIEW);
    }

    @Test
    void getProposalById_proposalNotFound_throwsProposalNotFound() {
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalById(1L, 999L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROPOSAL_NOT_FOUND);
    }

    @Test
    void getProposalById_projectNotFound_throwsProjectNotFound() {
        when(projectRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalById(99L, 1L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // createProposal
    // -------------------------------------------------------------------------

    @Test
    void createProposal_firstProposal_setsVersionOne() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> {
            Proposal p = inv.getArgument(0);
            p.setId(1L);
            return p;
        });
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("First draft");
        req.setPreviewUrl("https://figma.com/design1");

        ProposalResponse result = proposalService.createProposal(1L, req);

        assertThat(result.getVersion()).isEqualTo(1);
    }

    @Test
    void createProposal_existingProposals_incrementsVersion() {
        Proposal existing = buildProposal(1L, 3, ProposalStatus.REVISION_REQUESTED);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(List.of(existing));
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> {
            Proposal p = inv.getArgument(0);
            p.setId(2L);
            return p;
        });
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("Revised");
        req.setPreviewUrl("https://figma.com/design2");

        ProposalResponse result = proposalService.createProposal(1L, req);

        assertThat(result.getVersion()).isEqualTo(4);
    }

    @Test
    void createProposal_setsStatusPendingReview() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> inv.getArgument(0));
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        CreateProposalRequest req = new CreateProposalRequest();
        proposalService.createProposal(1L, req);

        verify(proposalRepository).save(argThat(p -> p.getStatus() == ProposalStatus.PENDING_REVIEW));
    }

    @Test
    void createProposal_logsActivity() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> inv.getArgument(0));
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        proposalService.createProposal(1L, new CreateProposalRequest());

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Proposal v1 uploaded")));
    }

    // -------------------------------------------------------------------------
    // submitDecision
    // -------------------------------------------------------------------------

    @Test
    void submitDecision_approve_setsStatusApproved() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");

        ProposalResponse result = proposalService.submitDecision(1L, 5L, req);

        assertThat(result.getStatus()).isEqualTo(ProposalStatus.APPROVED);
    }

    @Test
    void submitDecision_revise_setsStatusRevisionRequested() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("revise");

        ProposalResponse result = proposalService.submitDecision(1L, 5L, req);

        assertThat(result.getStatus()).isEqualTo(ProposalStatus.REVISION_REQUESTED);
    }

    @Test
    void submitDecision_reviseWithComment_savesComment() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());
        when(proposalCommentRepository.save(any())).thenReturn(new ProposalComment());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("revise");
        req.setComment("Please change the color scheme");

        proposalService.submitDecision(1L, 5L, req);

        verify(proposalCommentRepository).save(argThat(c ->
                "Please change the color scheme".equals(c.getText())));
    }

    @Test
    void submitDecision_approveWithNoComment_doesNotSaveComment() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");
        req.setComment(null);

        proposalService.submitDecision(1L, 5L, req);

        verify(proposalCommentRepository, never()).save(any());
    }

    @Test
    void submitDecision_approveWithBlankComment_doesNotSaveComment() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");
        req.setComment("   ");

        proposalService.submitDecision(1L, 5L, req);

        verify(proposalCommentRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // getComments
    // -------------------------------------------------------------------------

    @Test
    void getComments_returnsListOrderedByCreatedAtAsc() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        ProposalComment c1 = buildComment(1L, "First comment");
        ProposalComment c2 = buildComment(2L, "Second comment");
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.findByProposalOrderByCreatedAtAsc(proposal))
                .thenReturn(List.of(c1, c2));

        List<ProposalCommentResponse> result = proposalService.getComments(1L, 5L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getText()).isEqualTo("First comment");
    }

    @Test
    void getComments_noComments_returnsEmptyList() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.findByProposalOrderByCreatedAtAsc(proposal))
                .thenReturn(Collections.emptyList());

        List<ProposalCommentResponse> result = proposalService.getComments(1L, 5L);

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // addComment
    // -------------------------------------------------------------------------

    @Test
    void addComment_savesAndReturnsComment() {
        Proposal proposal = buildProposal(5L, 1, ProposalStatus.PENDING_REVIEW);
        ProposalComment saved = buildComment(10L, "Great work!");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(5L)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.save(any(ProposalComment.class))).thenReturn(saved);

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Great work!");

        ProposalCommentResponse result = proposalService.addComment(1L, 5L, req);

        assertThat(result.getText()).isEqualTo("Great work!");
        verify(proposalCommentRepository).save(argThat(c -> "Great work!".equals(c.getText())));
    }

    @Test
    void addComment_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(99L)).thenReturn(Optional.empty());

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Comment");

        assertThatThrownBy(() -> proposalService.addComment(99L, 1L, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(Long id, String email, Role role) {
        return User.builder()
                .id(id)
                .email(email)
                .fullName("Test User")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject(Long id) {
        return Project.builder()
                .id(id)
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.MARKETING)
                .packageType(PackageType.STANDARD)
                .stage(ProjectStage.DESIGN)
                .status(ProjectStatus.ACTIVE)
                .price(new BigDecimal("1490"))
                .paid(BigDecimal.ZERO)
                .customer(user)
                .build();
    }

    private Proposal buildProposal(Long id, int version, ProposalStatus status) {
        return Proposal.builder()
                .id(id)
                .project(project)
                .version(version)
                .uploadedBy(user)
                .status(status)
                .note("Test note")
                .previewUrl("https://figma.com/test")
                .build();
    }

    private ProposalComment buildComment(Long id, String text) {
        return ProposalComment.builder()
                .id(id)
                .proposal(buildProposal(1L, 1, ProposalStatus.PENDING_REVIEW))
                .author(user)
                .text(text)
                .build();
    }
}

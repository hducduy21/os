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
import java.util.UUID;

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
    private static final UUID PROJECT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PROJECT_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID PROPOSAL_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID PROPOSAL_ID_1 = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID PROPOSAL_ID_2 = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID PROPOSAL_ID_NOT_FOUND = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID COMMENT_ID = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");

    private User user;
    private Project project;

    @BeforeEach
    void setUp() {
        user = buildUser(EMAIL, Role.CUSTOMER);
        project = buildProject(PROJECT_ID);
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
        Proposal p1 = buildProposal(PROPOSAL_ID_1, 1, ProposalStatus.REVISION_REQUESTED);
        Proposal p2 = buildProposal(PROPOSAL_ID_2, 2, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(List.of(p2, p1));

        List<ProposalResponse> result = proposalService.getProposalsForProject(PROJECT_ID);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getVersion()).isEqualTo(2);
        assertThat(result.get(1).getVersion()).isEqualTo(1);
    }

    @Test
    void getProposalsForProject_noProposals_returnsEmptyList() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());

        List<ProposalResponse> result = proposalService.getProposalsForProject(PROJECT_ID);

        assertThat(result).isEmpty();
    }

    @Test
    void getProposalsForProject_projectNotFound_throwsProjectNotFound() {
        when(projectRepository.findById(PROJECT_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalsForProject(PROJECT_ID_NOT_FOUND))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // getProposalById
    // -------------------------------------------------------------------------

    @Test
    void getProposalById_exists_returnsProposal() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        ProposalResponse result = proposalService.getProposalById(PROJECT_ID, PROPOSAL_ID);

        assertThat(result.getId()).isEqualTo(PROPOSAL_ID);
        assertThat(result.getStatus()).isEqualTo(ProposalStatus.PENDING_REVIEW);
    }

    @Test
    void getProposalById_proposalNotFound_throwsProposalNotFound() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalById(PROJECT_ID, PROPOSAL_ID_NOT_FOUND))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROPOSAL_NOT_FOUND);
    }

    @Test
    void getProposalById_projectNotFound_throwsProjectNotFound() {
        when(projectRepository.findById(PROJECT_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> proposalService.getProposalById(PROJECT_ID_NOT_FOUND, PROPOSAL_ID))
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
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> {
            Proposal p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("First draft");
        req.setPreviewUrl("https://figma.com/design1");

        ProposalResponse result = proposalService.createProposal(PROJECT_ID, req);

        assertThat(result.getVersion()).isEqualTo(1);
    }

    @Test
    void createProposal_existingProposals_incrementsVersion() {
        Proposal existing = buildProposal(PROPOSAL_ID_1, 3, ProposalStatus.REVISION_REQUESTED);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(List.of(existing));
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> {
            Proposal p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("Revised");
        req.setPreviewUrl("https://figma.com/design2");

        ProposalResponse result = proposalService.createProposal(PROJECT_ID, req);

        assertThat(result.getVersion()).isEqualTo(4);
    }

    @Test
    void createProposal_setsStatusPendingReview() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> inv.getArgument(0));
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        proposalService.createProposal(PROJECT_ID, new CreateProposalRequest());

        verify(proposalRepository).save(argThat(p -> p.getStatus() == ProposalStatus.PENDING_REVIEW));
    }

    @Test
    void createProposal_logsActivity() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findByProjectOrderByVersionDesc(project)).thenReturn(Collections.emptyList());
        when(proposalRepository.save(any(Proposal.class))).thenAnswer(inv -> inv.getArgument(0));
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        proposalService.createProposal(PROJECT_ID, new CreateProposalRequest());

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Proposal v1 uploaded")));
    }

    // -------------------------------------------------------------------------
    // submitDecision
    // -------------------------------------------------------------------------

    @Test
    void submitDecision_approve_setsStatusApproved() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");

        ProposalResponse result = proposalService.submitDecision(PROJECT_ID, PROPOSAL_ID, req);

        assertThat(result.getStatus()).isEqualTo(ProposalStatus.APPROVED);
    }

    @Test
    void submitDecision_revise_setsStatusRevisionRequested() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("revise");

        ProposalResponse result = proposalService.submitDecision(PROJECT_ID, PROPOSAL_ID, req);

        assertThat(result.getStatus()).isEqualTo(ProposalStatus.REVISION_REQUESTED);
    }

    @Test
    void submitDecision_reviseWithComment_savesComment() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());
        when(proposalCommentRepository.save(any())).thenReturn(new ProposalComment());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("revise");
        req.setComment("Please change the color scheme");

        proposalService.submitDecision(PROJECT_ID, PROPOSAL_ID, req);

        verify(proposalCommentRepository).save(argThat(c ->
                "Please change the color scheme".equals(c.getText())));
    }

    @Test
    void submitDecision_approveWithNoComment_doesNotSaveComment() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");
        req.setComment(null);

        proposalService.submitDecision(PROJECT_ID, PROPOSAL_ID, req);

        verify(proposalCommentRepository, never()).save(any());
    }

    @Test
    void submitDecision_approveWithBlankComment_doesNotSaveComment() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");
        req.setComment("   ");

        proposalService.submitDecision(PROJECT_ID, PROPOSAL_ID, req);

        verify(proposalCommentRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // getComments
    // -------------------------------------------------------------------------

    @Test
    void getComments_returnsListOrderedByCreatedAtAsc() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        ProposalComment c1 = buildComment(COMMENT_ID, "First comment");
        ProposalComment c2 = buildComment(UUID.randomUUID(), "Second comment");
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.findByProposalOrderByCreatedAtAsc(proposal))
                .thenReturn(List.of(c1, c2));

        List<ProposalCommentResponse> result = proposalService.getComments(PROJECT_ID, PROPOSAL_ID);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getText()).isEqualTo("First comment");
    }

    @Test
    void getComments_noComments_returnsEmptyList() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.findByProposalOrderByCreatedAtAsc(proposal))
                .thenReturn(Collections.emptyList());

        List<ProposalCommentResponse> result = proposalService.getComments(PROJECT_ID, PROPOSAL_ID);

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // addComment
    // -------------------------------------------------------------------------

    @Test
    void addComment_savesAndReturnsComment() {
        Proposal proposal = buildProposal(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        ProposalComment saved = buildComment(COMMENT_ID, "Great work!");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(proposalCommentRepository.save(any(ProposalComment.class))).thenReturn(saved);

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Great work!");

        ProposalCommentResponse result = proposalService.addComment(PROJECT_ID, PROPOSAL_ID, req);

        assertThat(result.getText()).isEqualTo("Great work!");
        verify(proposalCommentRepository).save(argThat(c -> "Great work!".equals(c.getText())));
    }

    @Test
    void addComment_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(projectRepository.findById(PROJECT_ID_NOT_FOUND)).thenReturn(Optional.empty());

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Comment");

        assertThatThrownBy(() -> proposalService.addComment(PROJECT_ID_NOT_FOUND, PROPOSAL_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(String email, Role role) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .fullName("Test User")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject(UUID id) {
        return Project.builder()
                .id(id)
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .stage(ProjectStage.BUILD)
                .status(ProjectStatus.ACTIVE)
                .price(new BigDecimal("1490"))
                .paid(BigDecimal.ZERO)
                .customer(user)
                .build();
    }

    private Proposal buildProposal(UUID id, int version, ProposalStatus status) {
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

    private ProposalComment buildComment(UUID id, String text) {
        return ProposalComment.builder()
                .id(id)
                .proposal(buildProposal(PROPOSAL_ID_1, 1, ProposalStatus.PENDING_REVIEW))
                .author(user)
                .text(text)
                .build();
    }
}

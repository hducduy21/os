package com.fis.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.dto.request.AddCommentRequest;
import com.fis.OS.dto.request.CreateProposalRequest;
import com.fis.OS.dto.request.ProposalDecisionRequest;
import com.fis.OS.dto.response.ProposalCommentResponse;
import com.fis.OS.dto.response.ProposalResponse;
import com.fis.OS.entity.enums.ProposalStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import com.fis.OS.service.ProposalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link ProposalController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProposalControllerTest {

    @Mock
    private ProposalService proposalService;

    @InjectMocks
    private ProposalController proposalController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final UUID PROJECT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PROJECT_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID PROPOSAL_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID PROPOSAL_ID_2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID PROPOSAL_ID_NOT_FOUND = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID COMMENT_ID = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(proposalController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/projects/{projectId}/proposals
    // -------------------------------------------------------------------------

    @Test
    void getProposals_returns200WithList() throws Exception {
        ProposalResponse p = buildProposalResponse(PROPOSAL_ID, 1, ProposalStatus.PENDING_REVIEW);
        when(proposalService.getProposalsForProject(PROJECT_ID)).thenReturn(List.of(p));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Proposals retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(PROPOSAL_ID.toString()))
                .andExpect(jsonPath("$.data[0].version").value(1));
    }

    @Test
    void getProposals_projectNotFound_returns404() throws Exception {
        when(proposalService.getProposalsForProject(PROJECT_ID_NOT_FOUND))
                .thenThrow(new AppException(ErrorCode.PROJECT_NOT_FOUND));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID_NOT_FOUND + "/proposals"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals
    // -------------------------------------------------------------------------

    @Test
    void createProposal_returns201WithProposal() throws Exception {
        ProposalResponse p = buildProposalResponse(PROPOSAL_ID_2, 1, ProposalStatus.PENDING_REVIEW);
        when(proposalService.createProposal(eq(PROJECT_ID), any())).thenReturn(p);

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("First design");
        req.setPreviewUrl("https://figma.com/design");

        mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/proposals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Proposal created successfully"));
    }

    // -------------------------------------------------------------------------
    // GET /api/projects/{projectId}/proposals/{proposalId}
    // -------------------------------------------------------------------------

    @Test
    void getProposal_returns200WithProposal() throws Exception {
        ProposalResponse p = buildProposalResponse(PROPOSAL_ID, 2, ProposalStatus.APPROVED);
        when(proposalService.getProposalById(PROJECT_ID, PROPOSAL_ID)).thenReturn(p);

        mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/proposals/" + PROPOSAL_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(PROPOSAL_ID.toString()))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    void getProposal_notFound_returns404() throws Exception {
        when(proposalService.getProposalById(PROJECT_ID, PROPOSAL_ID_NOT_FOUND))
                .thenThrow(new AppException(ErrorCode.PROPOSAL_NOT_FOUND));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/proposals/" + PROPOSAL_ID_NOT_FOUND))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals/{proposalId}/decision
    // -------------------------------------------------------------------------

    @Test
    void submitDecision_returns200WithUpdatedProposal() throws Exception {
        ProposalResponse p = buildProposalResponse(PROPOSAL_ID, 1, ProposalStatus.APPROVED);
        when(proposalService.submitDecision(eq(PROJECT_ID), eq(PROPOSAL_ID), any())).thenReturn(p);

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");

        mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/proposals/" + PROPOSAL_ID + "/decision")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.message").value("Decision submitted successfully"));
    }

    // -------------------------------------------------------------------------
    // GET /api/projects/{projectId}/proposals/{proposalId}/comments
    // -------------------------------------------------------------------------

    @Test
    void getComments_returns200WithList() throws Exception {
        ProposalCommentResponse comment = buildCommentResponse(COMMENT_ID, "Great design!");
        when(proposalService.getComments(PROJECT_ID, PROPOSAL_ID)).thenReturn(List.of(comment));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/proposals/" + PROPOSAL_ID + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].text").value("Great design!"));
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals/{proposalId}/comments
    // -------------------------------------------------------------------------

    @Test
    void addComment_returns201WithComment() throws Exception {
        ProposalCommentResponse comment = buildCommentResponse(COMMENT_ID, "Please adjust colors");
        when(proposalService.addComment(eq(PROJECT_ID), eq(PROPOSAL_ID), any())).thenReturn(comment);

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Please adjust colors");

        mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/proposals/" + PROPOSAL_ID + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.text").value("Please adjust colors"))
                .andExpect(jsonPath("$.message").value("Comment added successfully"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ProposalResponse buildProposalResponse(UUID id, int version, ProposalStatus status) {
        return ProposalResponse.builder()
                .id(id)
                .version(version)
                .status(status)
                .previewUrl("https://figma.com/design")
                .note("Test note")
                .uploadedByName("Admin User")
                .build();
    }

    private ProposalCommentResponse buildCommentResponse(UUID id, String text) {
        return ProposalCommentResponse.builder()
                .id(id)
                .authorName("Test User")
                .authorRole("CUSTOMER")
                .text(text)
                .build();
    }
}

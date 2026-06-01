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
        ProposalResponse p = buildProposalResponse(1L, 1, ProposalStatus.PENDING_REVIEW);
        when(proposalService.getProposalsForProject(1L)).thenReturn(List.of(p));

        mockMvc.perform(get("/api/projects/1/proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Proposals retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].version").value(1));
    }

    @Test
    void getProposals_projectNotFound_returns404() throws Exception {
        when(proposalService.getProposalsForProject(99L))
                .thenThrow(new AppException(ErrorCode.PROJECT_NOT_FOUND));

        mockMvc.perform(get("/api/projects/99/proposals"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals
    // -------------------------------------------------------------------------

    @Test
    void createProposal_returns201WithProposal() throws Exception {
        ProposalResponse p = buildProposalResponse(2L, 1, ProposalStatus.PENDING_REVIEW);
        when(proposalService.createProposal(eq(1L), any())).thenReturn(p);

        CreateProposalRequest req = new CreateProposalRequest();
        req.setNote("First design");
        req.setPreviewUrl("https://figma.com/design");

        mockMvc.perform(post("/api/projects/1/proposals")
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
        ProposalResponse p = buildProposalResponse(5L, 2, ProposalStatus.APPROVED);
        when(proposalService.getProposalById(1L, 5L)).thenReturn(p);

        mockMvc.perform(get("/api/projects/1/proposals/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    void getProposal_notFound_returns404() throws Exception {
        when(proposalService.getProposalById(1L, 999L))
                .thenThrow(new AppException(ErrorCode.PROPOSAL_NOT_FOUND));

        mockMvc.perform(get("/api/projects/1/proposals/999"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals/{proposalId}/decision
    // -------------------------------------------------------------------------

    @Test
    void submitDecision_returns200WithUpdatedProposal() throws Exception {
        ProposalResponse p = buildProposalResponse(5L, 1, ProposalStatus.APPROVED);
        when(proposalService.submitDecision(eq(1L), eq(5L), any())).thenReturn(p);

        ProposalDecisionRequest req = new ProposalDecisionRequest();
        req.setDecision("approve");

        mockMvc.perform(post("/api/projects/1/proposals/5/decision")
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
        ProposalCommentResponse comment = buildCommentResponse(1L, "Great design!");
        when(proposalService.getComments(1L, 5L)).thenReturn(List.of(comment));

        mockMvc.perform(get("/api/projects/1/proposals/5/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].text").value("Great design!"));
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{projectId}/proposals/{proposalId}/comments
    // -------------------------------------------------------------------------

    @Test
    void addComment_returns201WithComment() throws Exception {
        ProposalCommentResponse comment = buildCommentResponse(10L, "Please adjust colors");
        when(proposalService.addComment(eq(1L), eq(5L), any())).thenReturn(comment);

        AddCommentRequest req = new AddCommentRequest();
        req.setText("Please adjust colors");

        mockMvc.perform(post("/api/projects/1/proposals/5/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.text").value("Please adjust colors"))
                .andExpect(jsonPath("$.message").value("Comment added successfully"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ProposalResponse buildProposalResponse(Long id, int version, ProposalStatus status) {
        return ProposalResponse.builder()
                .id(id)
                .version(version)
                .status(status)
                .previewUrl("https://figma.com/design")
                .note("Test note")
                .uploadedByName("Admin User")
                .build();
    }

    private ProposalCommentResponse buildCommentResponse(Long id, String text) {
        return ProposalCommentResponse.builder()
                .id(id)
                .authorName("Test User")
                .authorRole("CUSTOMER")
                .text(text)
                .build();
    }
}

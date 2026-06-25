package com.fis.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import com.fis.OS.service.InvoiceService;
import com.fis.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

    @Mock
    private ProjectService projectService;

    @Mock
    private InvoiceService invoiceService;

    @InjectMocks
    private AdminController adminController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final UUID PROJECT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PROJECT_ID_99 = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID INVOICE_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID INVOICE_ID_999 = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    private static final UUID LEAD_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(adminController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/admin/projects
    // -------------------------------------------------------------------------

    @Test
    void getAllProjects_returns200WithList() throws Exception {
        ProjectSummaryResponse p = buildSummary(PROJECT_ID);
        when(projectService.getAllProjects()).thenReturn(List.of(p));

        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("All projects retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(PROJECT_ID.toString()));
    }

    @Test
    void getAllProjects_empty_returns200WithEmptyList() throws Exception {
        when(projectService.getAllProjects()).thenReturn(List.of());

        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    // -------------------------------------------------------------------------
    // PATCH /api/admin/projects/{id}/stage
    // -------------------------------------------------------------------------

    @Test
    void advanceStage_returns200WithUpdatedProject() throws Exception {
        ProjectSummaryResponse updated = buildSummary(PROJECT_ID);
        when(projectService.advanceStage(PROJECT_ID)).thenReturn(updated);

        mockMvc.perform(patch("/api/admin/projects/" + PROJECT_ID + "/stage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Project stage advanced successfully"));
    }

    @Test
    void advanceStage_atFinalStage_returns400() throws Exception {
        when(projectService.advanceStage(PROJECT_ID))
                .thenThrow(new AppException(ErrorCode.INVALID_STAGE_TRANSITION));

        mockMvc.perform(patch("/api/admin/projects/" + PROJECT_ID + "/stage"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void advanceStage_projectNotFound_returns404() throws Exception {
        when(projectService.advanceStage(PROJECT_ID_99))
                .thenThrow(new AppException(ErrorCode.PROJECT_NOT_FOUND));

        mockMvc.perform(patch("/api/admin/projects/" + PROJECT_ID_99 + "/stage"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // POST /api/admin/projects/{id}/lead
    // -------------------------------------------------------------------------

    @Test
    void assignLead_returns200WithUpdatedProject() throws Exception {
        ProjectSummaryResponse updated = buildSummary(PROJECT_ID);
        when(projectService.assignLead(eq(PROJECT_ID), any())).thenReturn(updated);

        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        mockMvc.perform(post("/api/admin/projects/" + PROJECT_ID + "/lead")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Lead assigned successfully"));
    }

    @Test
    void assignLead_leadNotFound_returns404() throws Exception {
        when(projectService.assignLead(eq(PROJECT_ID), any()))
                .thenThrow(new AppException(ErrorCode.USER_NOT_FOUND));

        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        mockMvc.perform(post("/api/admin/projects/" + PROJECT_ID + "/lead")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // GET /api/admin/invoices
    // -------------------------------------------------------------------------

    @Test
    void getAllInvoices_returns200WithList() throws Exception {
        InvoiceResponse invoice = buildInvoiceResponse(INVOICE_ID);
        when(invoiceService.getAllInvoices()).thenReturn(List.of(invoice));

        mockMvc.perform(get("/api/admin/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("All invoices retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(INVOICE_ID.toString()));
    }

    // -------------------------------------------------------------------------
    // PATCH /api/admin/invoices/{id}/confirm
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_returns200WithConfirmedInvoice() throws Exception {
        InvoiceResponse invoice = buildInvoiceResponse(INVOICE_ID);
        when(invoiceService.confirmPayment(INVOICE_ID)).thenReturn(invoice);

        mockMvc.perform(patch("/api/admin/invoices/" + INVOICE_ID + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Payment confirmed successfully"));
    }

    @Test
    void confirmPayment_alreadyPaid_returns409() throws Exception {
        when(invoiceService.confirmPayment(INVOICE_ID))
                .thenThrow(new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED));

        mockMvc.perform(patch("/api/admin/invoices/" + INVOICE_ID + "/confirm"))
                .andExpect(status().isConflict());
    }

    @Test
    void confirmPayment_invoiceNotFound_returns404() throws Exception {
        when(invoiceService.confirmPayment(INVOICE_ID_999))
                .thenThrow(new AppException(ErrorCode.INVOICE_NOT_FOUND));

        mockMvc.perform(patch("/api/admin/invoices/" + INVOICE_ID_999 + "/confirm"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ProjectSummaryResponse buildSummary(UUID id) {
        return ProjectSummaryResponse.builder()
                .id(id)
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .stage(ProjectStage.REQUIREMENTS)
                .status(ProjectStatus.ACTIVE)
                .progress(8)
                .price(new BigDecimal("1490"))
                .paid(BigDecimal.ZERO)
                .customerName("Customer")
                .build();
    }

    private InvoiceResponse buildInvoiceResponse(UUID id) {
        return InvoiceResponse.builder()
                .id(id)
                .invoiceNumber("INV-2025-0001")
                .projectName("Test Project")
                .projectCode("FIS-2025-0001")
                .kind(InvoiceKind.DEPOSIT)
                .amount(new BigDecimal("495"))
                .status(InvoiceStatus.PAID)
                .build();
    }
}

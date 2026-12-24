package com.orivo.OS.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.startsWith;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.request.AssignLeadRequest;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.ContractTemplateDataBuilder;
import com.orivo.OS.service.ContractRecordService;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.CustomerSignValidator;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.StorageService;
import com.orivo.OS.service.impl.ContractGenerationTxImpl;
import com.orivo.OS.service.impl.ContractServiceImpl;
import jakarta.persistence.EntityManager;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.access.prepost.PreAuthorize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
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

    @Mock
    private ContractService contractService;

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
        when(projectService.getAllProjects(null)).thenReturn(List.of(p));

        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("All projects retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(PROJECT_ID.toString()));
    }

    @Test
    void getAllProjects_empty_returns200WithEmptyList() throws Exception {
        when(projectService.getAllProjects(null)).thenReturn(List.of());

        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void getAllProjects_withStage_passesStageToService(ProjectStage stage) throws Exception {
        when(projectService.getAllProjects(stage)).thenReturn(List.of(buildSummary(PROJECT_ID)));

        mockMvc.perform(get("/api/admin/projects").param("stage", stage.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(PROJECT_ID.toString()));

        verify(projectService).getAllProjects(stage);
    }

    @Test
    void getAllProjects_noStage_callsServiceWithNull() throws Exception {
        when(projectService.getAllProjects(null)).thenReturn(List.of());

        mockMvc.perform(get("/api/admin/projects")).andExpect(status().isOk());

        verify(projectService).getAllProjects(null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SIGN_OFF", "build", "Build", "", " ", "UNKNOWN"})
    void getAllProjects_invalidStage_returns400(String value) throws Exception {
        mockMvc.perform(get("/api/admin/projects").param("stage", value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));

        verifyNoInteractions(projectService);
    }

    @Test
    void getAllProjects_emptyStageInQueryString_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/projects?stage="))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));

        verifyNoInteractions(projectService);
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

    @Test
    void assignLead_invalidLead_returns400WithCode() throws Exception {
        when(projectService.assignLead(eq(PROJECT_ID), any()))
                .thenThrow(new AppException(ErrorCode.INVALID_LEAD));

        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        mockMvc.perform(post("/api/admin/projects/" + PROJECT_ID + "/lead")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_LEAD"))
                .andExpect(jsonPath("$.message").value("The project lead must be an admin"));
    }

    // -------------------------------------------------------------------------
    // POST /api/admin/projects/{id}/contract/generate
    // -------------------------------------------------------------------------

    @Test
    void generateContract_generatesThenReturnsRefreshedDetail() throws Exception {
        when(projectService.getProjectById(PROJECT_ID)).thenReturn(ProjectDetailResponse.builder()
                .id(PROJECT_ID)
                .step(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)
                .contractAvailable(true)
                .build());

        mockMvc.perform(post(generateUrl(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Contract generated successfully"))
                .andExpect(jsonPath("$.data.id").value(PROJECT_ID.toString()))
                .andExpect(jsonPath("$.data.step").value("CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN"))
                .andExpect(jsonPath("$.data.contractAvailable").value(true))
                .andExpect(jsonPath("$.data.contractFileKey").doesNotExist());

        InOrder order = inOrder(contractService, projectService);
        order.verify(contractService).generate(PROJECT_ID);
        order.verify(projectService).getProjectById(PROJECT_ID);
    }

    @ParameterizedTest
    @CsvSource({
            "PROJECT_NOT_FOUND, 404",
            "PROJECT_NOT_ACTIVE, 400",
            "INVALID_STEP, 400",
            "CONTRACT_TEMPLATE_MISSING, 500",
            "CONTRACT_GENERATION_FAILED, 500"
    })
    void generateContract_serviceError_isMappedAndDetailNotLoaded(ErrorCode code, int httpStatus) throws Exception {
        doThrow(new AppException(code)).when(contractService).generate(PROJECT_ID);

        mockMvc.perform(post(generateUrl(PROJECT_ID)))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(projectService);
    }

    @Test
    void generateContract_secondCall_isRejectedWithoutSecondFileOrNotification() throws Exception {
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        ContractRepository contractRepository = mock(ContractRepository.class);
        ContractRecordService contractRecordService = mock(ContractRecordService.class);
        ContractPdfService contractPdfService = mock(ContractPdfService.class);
        StorageService storageService = mock(StorageService.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
        ContractService realContractService = new ContractServiceImpl(projectRepository, contractRepository,
                contractRecordService, new ContractGenerationTxImpl(projectRepository, contractRepository,
                new ProjectStateMachine(), contractPdfService, mock(ContractTemplateDataBuilder.class),
                storageService, eventPublisher,
                mock(EntityManager.class), Clock.systemUTC(), mock(ProjectActivityService.class),
                mock(com.orivo.OS.service.SigningCodeTx.class),
                mock(com.orivo.OS.service.SignerInfoPrintCheck.class)),
                storageService, mock(CustomerSignValidator.class), mock(ContractSigningTx.class),
                mock(com.orivo.OS.service.SignCodeService.class));
        Project project = Project.builder().id(PROJECT_ID).name("Shop")
                .customer(User.builder().email("c@example.com").build())
                .status(ProjectStatus.ACTIVE).step(ProjectStep.CONFIRM_CONTRACT_GENERATING).build();
        Contract contract = Contract.builder().projectId(PROJECT_ID).contractNumber("FP-2026-0001").build();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(contract));
        when(contractRecordService.ensureFor(PROJECT_ID)).thenReturn(contract);
        when(contractPdfService.render(any(), any(), any())).thenReturn(new byte[]{1});
        when(projectService.getProjectById(PROJECT_ID))
                .thenReturn(ProjectDetailResponse.builder().id(PROJECT_ID).build());
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new AdminController(projectService, invoiceService, null, realContractService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post(generateUrl(PROJECT_ID))).andExpect(status().isOk());
        mvc.perform(post(generateUrl(PROJECT_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(contractRecordService).ensureFor(PROJECT_ID);
        verify(contractPdfService).render(any(), any(), any());
        verify(storageService).putBytes(startsWith("project/" + PROJECT_ID + "/contract/"), any(),
                eq("application/pdf"));
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.CONTRACT_READY);
        assertThat(event.getValue().projectId()).isEqualTo(PROJECT_ID);
        verify(projectService).getProjectById(PROJECT_ID);
    }

    // -------------------------------------------------------------------------
    // GET /api/admin/invoices
    // -------------------------------------------------------------------------

    @Test
    void getAllInvoices_returns200WithList() throws Exception {
        InvoiceResponse invoice = buildInvoiceResponse(INVOICE_ID);
        when(invoiceService.getAllInvoices(null)).thenReturn(List.of(invoice));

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
    // POST /api/admin/projects/{id}/contract/identity-verification
    // -------------------------------------------------------------------------

    private static final String VERIFY_BODY =
            "{\"method\":\"VIDEO_CALL\",\"note\":\"checked\",\"documentRevision\":2}";

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder verifyRequest(UUID id) {
        return post("/api/admin/projects/" + id + "/contract/identity-verification")
                .contentType(MediaType.APPLICATION_JSON).content(VERIFY_BODY);
    }

    @Test
    void verifyIdentity_verifiesThenReturnsRefreshedDetail() throws Exception {
        User admin = User.builder().email("admin@example.com").role(Role.ADMIN).build();
        admin.setId(UUID.randomUUID());
        when(projectService.getProjectById(PROJECT_ID)).thenReturn(ProjectDetailResponse.builder()
                .id(PROJECT_ID).step(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION)
                .identityVerifiedAt(java.time.Instant.parse("2026-12-15T10:00:00Z")).build());

        mockMvc.perform(verifyRequest(PROJECT_ID).principal(adminAuth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Identity verified"))
                .andExpect(jsonPath("$.data.step").value("CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"))
                .andExpect(jsonPath("$.data.identityVerifiedAt").value("2026-12-15T10:00:00Z"));

        InOrder order = inOrder(contractService, projectService);
        ArgumentCaptor<IdentityVerificationRequest> body = ArgumentCaptor.forClass(IdentityVerificationRequest.class);
        order.verify(contractService).verifyIdentity(eq(PROJECT_ID), eq(admin.getId()), body.capture());
        assertThat(body.getValue().getMethod()).isEqualTo("VIDEO_CALL");
        assertThat(body.getValue().getNote()).isEqualTo("checked");
        assertThat(body.getValue().getDocumentRevision()).isEqualTo(2);
        order.verify(projectService).getProjectById(PROJECT_ID);
    }

    @Test
    void verifyIdentity_noAuthentication_returns401NothingCalled() throws Exception {
        mockMvc.perform(verifyRequest(PROJECT_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(contractService, projectService);
    }

    @ParameterizedTest
    @CsvSource({
            "INVALID_STEP, 400",
            "SIGNER_INFO_REQUIRED, 400",
            "DOCUMENT_CHANGED, 409",
            "PROJECT_NOT_ACTIVE, 400",
            "PROJECT_NOT_FOUND, 404",
            "UNAUTHORIZED, 401"
    })
    void verifyIdentity_serviceError_isMappedWithCodeAndDetailNotLoaded(ErrorCode code, int httpStatus)
            throws Exception {
        User admin = User.builder().email("admin@example.com").role(Role.ADMIN).build();
        admin.setId(UUID.randomUUID());
        doThrow(new AppException(code)).when(contractService).verifyIdentity(eq(PROJECT_ID), eq(admin.getId()), any());

        mockMvc.perform(verifyRequest(PROJECT_ID).principal(adminAuth(admin)))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code.name()));

        verifyNoInteractions(projectService);
    }

    // -------------------------------------------------------------------------
    // POST /api/admin/projects/{id}/contract/orivo-sign
    // -------------------------------------------------------------------------

    private static final String ORIVO_SIGN_BODY = "{\"signatureImage\":\"abc\"}";

    private static org.springframework.security.core.Authentication adminAuth(User admin) {
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                admin, null, admin.getAuthorities());
    }

    @Test
    void orivoSign_signsThenReturnsRefreshedDetail() throws Exception {
        User admin = User.builder().email("admin@example.com").role(Role.ADMIN).build();
        admin.setId(UUID.randomUUID());
        when(projectService.getProjectById(PROJECT_ID)).thenReturn(ProjectDetailResponse.builder()
                .id(PROJECT_ID).step(ProjectStep.BUILD).progress(75).build());

        mockMvc.perform(post(orivoSignUrl(PROJECT_ID)).principal(adminAuth(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(ORIVO_SIGN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.stage").doesNotExist())
                .andExpect(jsonPath("$.data.progress").value(75))
                .andExpect(jsonPath("$.data.step").value("BUILD"));

        InOrder order = inOrder(contractService, projectService);
        order.verify(contractService).orivoSign(eq(PROJECT_ID), eq(admin.getId()),
                argThat(r -> "abc".equals(r.getSignatureImage())));
        order.verify(projectService).getProjectById(PROJECT_ID);
    }

    @Test
    void orivoSign_missingBody_passesNullRequestToService() throws Exception {
        User admin = User.builder().email("admin@example.com").role(Role.ADMIN).build();
        admin.setId(UUID.randomUUID());
        doThrow(new AppException(ErrorCode.INVALID_SIGNATURE)).when(contractService)
                .orivoSign(PROJECT_ID, admin.getId(), null);

        mockMvc.perform(post(orivoSignUrl(PROJECT_ID)).principal(adminAuth(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));

        verifyNoInteractions(projectService);
    }

    @Test
    void orivoSign_noAuthentication_returns401() throws Exception {
        mockMvc.perform(post(orivoSignUrl(PROJECT_ID)).contentType(MediaType.APPLICATION_JSON).content(ORIVO_SIGN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(contractService, projectService);
    }

    @ParameterizedTest
    @CsvSource({
            "IDENTITY_NOT_VERIFIED, 400",
            "INVALID_STEP, 400",
            "PROJECT_NOT_ACTIVE, 400",
            "PROJECT_NOT_FOUND, 404",
            "CONTRACT_NOT_FOUND, 404",
            "SIGN_PLACEHOLDER_NOT_FOUND, 422",
            "CONTRACT_SIGNING_FAILED, 500",
            "UNAUTHORIZED, 401"
    })
    void orivoSign_serviceError_isMappedWithCodeAndDetailNotLoaded(ErrorCode code, int httpStatus) throws Exception {
        User admin = User.builder().email("admin@example.com").role(Role.ADMIN).build();
        admin.setId(UUID.randomUUID());
        doThrow(new AppException(code)).when(contractService).orivoSign(eq(PROJECT_ID), eq(admin.getId()), any());

        mockMvc.perform(post(orivoSignUrl(PROJECT_ID)).principal(adminAuth(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(ORIVO_SIGN_BODY))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(code.name()));

        verifyNoInteractions(projectService);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String orivoSignUrl(UUID id) {
        return "/api/admin/projects/" + id + "/contract/orivo-sign";
    }

    private String generateUrl(UUID id) {
        return "/api/admin/projects/" + id + "/contract/generate";
    }

    private ProjectSummaryResponse buildSummary(UUID id) {
        return ProjectSummaryResponse.builder()
                .id(id)
                .code("ORV-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .step(ProjectStep.REQUIREMENT_ANALYSIS)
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
                .projectCode("ORV-2025-0001")
                .kind(InvoiceKind.DEPOSIT)
                .amount(new BigDecimal("495"))
                .status(InvoiceStatus.PAID)
                .build();
    }

    // -------------------------------------------------------------------------
    // POST /api/admin/invoices/{id}/transfer-rejection, status filter (US-133)
    // -------------------------------------------------------------------------

    @Test
    void rejectTransfer_passesReasonToServiceAndReturns200() throws Exception {
        when(invoiceService.rejectTransfer(INVOICE_ID, "No money")).thenReturn(buildInvoiceResponse(INVOICE_ID));

        mockMvc.perform(post("/api/admin/invoices/" + INVOICE_ID + "/transfer-rejection")
                        .contentType("application/json").content("{\"reason\":\"No money\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(INVOICE_ID.toString()));
    }

    @Test
    void rejectTransfer_notWaiting_returns409() throws Exception {
        when(invoiceService.rejectTransfer(INVOICE_ID, "x"))
                .thenThrow(new AppException(ErrorCode.TRANSFER_NOT_REPORTED));

        mockMvc.perform(post("/api/admin/invoices/" + INVOICE_ID + "/transfer-rejection")
                        .contentType("application/json").content("{\"reason\":\"x\"}"))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"reason\":\"   \"}"})
    void rejectTransfer_missingReason_returns400WithoutCallingService(String body) throws Exception {
        mockMvc.perform(post("/api/admin/invoices/" + INVOICE_ID + "/transfer-rejection")
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(invoiceService);
    }

    @Test
    void getAllInvoices_withStatus_passesItToService() throws Exception {
        when(invoiceService.getAllInvoices(InvoiceStatus.AWAITING_CONFIRMATION)).thenReturn(List.of());

        mockMvc.perform(get("/api/admin/invoices").param("status", "AWAITING_CONFIRMATION"))
                .andExpect(status().isOk());

        verify(invoiceService).getAllInvoices(InvoiceStatus.AWAITING_CONFIRMATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "WAITING", "paid"})
    void getAllInvoices_invalidStatus_returns400(String value) throws Exception {
        mockMvc.perform(get("/api/admin/invoices").param("status", value))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(invoiceService);
    }

    @Test
    void invoiceAdminEndpoints_areAdminOnly() {
        assertThat(AdminController.class.getAnnotation(PreAuthorize.class).value()).contains("ADMIN");
    }
}

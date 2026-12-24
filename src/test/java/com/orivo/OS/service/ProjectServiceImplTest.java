package com.orivo.OS.service;

import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import java.util.Map;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.dto.event.NotificationEvent;
import org.springframework.web.multipart.MultipartFile;
import java.util.Arrays;
import java.io.IOException;
import org.springframework.mock.web.MockMultipartFile;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.event.ContractGenerationRequestedEvent;
import com.orivo.OS.dto.request.AssignLeadRequest;
import com.orivo.OS.dto.request.CreateProjectRequest;
import com.orivo.OS.dto.request.PriceConfirmationRequest;
import com.orivo.OS.dto.request.SetPriceRequest;
import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PointRateChangedException;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.ChatService;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.ProjectBalanceInvoiceService;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.impl.ProjectServiceImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectServiceImplTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectReferenceRepository projectReferenceRepository;
    @Mock
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceNumberAllocator invoiceNumberAllocator;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ChatService chatService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private EntityManager entityManager;
    @Mock
    private StorageService storageService;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ProjectCodeAllocator projectCodeAllocator;
    @Mock
    private ProjectBalanceInvoiceService projectBalanceInvoiceService;
    @Mock
    private ProjectStatusChangeRepository projectStatusChangeRepository;
    @Mock
    private Clock clock;

    @Spy
    private ProjectStateMachine projectStateMachine;

    @InjectMocks
    private ProjectServiceImpl projectService;

    private static final String EMAIL = "customer@example.com";
    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID PROJECT_ID_2 = UUID.randomUUID();
    private static final UUID UNKNOWN_ID = UUID.randomUUID();
    private static final UUID LEAD_ID = UUID.randomUUID();
    /** 09:00 on 2026-12-13 in Vietnam. */
    private static final Instant NOW = Instant.parse("2026-12-13T02:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    private User customer;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(NOW);
        ReflectionTestUtils.setField(projectService, "paymentProperties", new PaymentProperties(
                new BigDecimal("26000"), new BigDecimal("2"), new PaymentProperties.Payos(1L, 1_000_000_000L)));
        // US-105: createProject delegates to the real registrar, wired with the same mocks
        ReflectionTestUtils.setField(projectService, "projectRegistrar", new ProjectRegistrar(projectRepository,
                projectCodeAllocator, projectActivityService, chatService));
        customer = buildCustomer();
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
    // getMyProjects
    // -------------------------------------------------------------------------

    @Test
    void getMyProjects_returnsMappedSummaries() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(project));

        List<ProjectSummaryResponse> result = projectService.getMyProjects();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo(PROJECT_ID);
        assertThat(result.get(0).getName()).isEqualTo("Test Project");
    }

    @Test
    void getMyProjects_noProjects_returnsEmptyList() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(Collections.emptyList());

        List<ProjectSummaryResponse> result = projectService.getMyProjects();

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // getProjectById
    // -------------------------------------------------------------------------

    @Test
    void getProjectById_customerOwnsProject_returnsDetail() {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getId()).isEqualTo(PROJECT_ID);
        assertThat(result.getStep().getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @Test
    void getProjectById_returnsDetailRegardlessOfCaller() {
        // Ownership/role enforcement now happens declaratively via @PreAuthorize +
        // ResourceAccess on the controller, so the service itself just fetches by ID.
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setCustomer(buildCustomer()); // different customer than the request principal
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getId()).isEqualTo(PROJECT_ID);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL, false",
            "'', false",
            "'   ', false",
            "project/abc/contract/contract.pdf, true"
    })
    void getProjectById_mapsContractAndAvailabilityFromRecord(String fileKey, boolean expected) {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(
                Contract.builder().contractNumber("FP-2026-0001").fileKey(fileKey).build()));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.isContractAvailable()).isEqualTo(expected);
        assertThat(result.getContract().getNumber()).isEqualTo("FP-2026-0001");
    }

    @Test
    void getProjectById_noRecord_ignoresLegacyFileKey() {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        project.setContractFileKey("contracts/abc/contract.pdf");
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.isContractAvailable()).isFalse();
        assertThat(result.getContract()).isNull();
    }

    @Test
    void getProjectById_projectNotFound_throwsProjectNotFound() {
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.getProjectById(UNKNOWN_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // createProject
    // -------------------------------------------------------------------------

    @Test
    void createProject_storesBudget() {
        CreateProjectRequest req = buildCreateRequest();
        req.setBudget(new BigDecimal("2000"));
        Project saved = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        saved.setBudget(new BigDecimal("2000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        ProjectSummaryResponse result = projectService.createProject(req, null);

        assertThat(result.getBudget()).isEqualByComparingTo("2000");
    }

    @Test
    void createProject_savesOnce_withCodeFromAllocator_neverCounts() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID_2, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectCodeAllocator.next()).thenReturn("ORV-2026-0042");
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        projectService.createProject(req, null);

        ArgumentCaptor<Project> cap = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository, times(1)).save(cap.capture());
        assertThat(cap.getValue().getCode()).isEqualTo("ORV-2026-0042");
        verify(projectCodeAllocator, times(1)).next();
        verify(projectRepository, never()).count();
    }

    @Test
    void createProject_allocatorFails_savesNothing() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        RuntimeException failure = new IllegalStateException("counter down");
        when(projectCodeAllocator.next()).thenThrow(failure);

        assertThatThrownBy(() -> projectService.createProject(buildCreateRequest(), null)).isSameAs(failure);

        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(chatService);
    }

    @Test
    void createProject_doesNotCreateInvoice() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        projectService.createProject(req, null);

        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void createProject_startsAtRequirementAnalysis() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(buildCreateRequest(), null);

        verify(projectRepository, atLeastOnce()).save(argThat(p -> p.getStep() == ProjectStep.REQUIREMENT_ANALYSIS
                && p.getStep() == ProjectStep.REQUIREMENT_ANALYSIS));
    }

    @Test
    void createProject_logsInitialActivity() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        projectService.createProject(req, null);

        verify(projectActivityService).record(any(), any(), argThat((String a) -> "Project created".equals(a)));
    }

    // -------------------------------------------------------------------------
    // advanceStage
    // -------------------------------------------------------------------------

    @Test
    void advanceStage_fromRequirements_movesToConfirmPriceEstimating() {
        Project project = buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS);
        stubAdvance(project);

        ProjectSummaryResponse result = projectService.advanceStage(PROJECT_ID);

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        assertThat(result.getProgress()).isEqualTo(30);
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
    }

    @Test
    void advanceStage_fromBuild_movesToHandoverStep() {
        Project project = buildProjectAt(ProjectStep.BUILD);
        stubAdvance(project);

        ProjectSummaryResponse result = projectService.advanceStage(PROJECT_ID);

        assertThat(result.getStep()).isEqualTo(ProjectStep.HANDOVER);
        assertThat(result.getProgress()).isEqualTo(100);
        assertThat(project.getStep()).isEqualTo(ProjectStep.HANDOVER);
        InOrder order = inOrder(projectRepository, projectBalanceInvoiceService);
        order.verify(projectRepository).save(project);
        order.verify(projectBalanceInvoiceService).issueAtHandover(project);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "PAUSED"}, mode = EnumSource.Mode.EXCLUDE)
    void advanceStage_notActive_isRejectedAndNothingChanges(ProjectStatus status) {
        Project project = buildProjectAt(ProjectStep.BUILD);
        project.setStatus(status);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertErrorCode(() -> projectService.advanceStage(PROJECT_ID), ErrorCode.PROJECT_NOT_ACTIVE);

        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectBalanceInvoiceService, eventPublisher);
    }

    @Test
    void advanceStage_beforeBuild_issuesNoBalanceInvoice() {
        stubAdvance(buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS));

        projectService.advanceStage(PROJECT_ID);

        verifyNoInteractions(projectBalanceInvoiceService);
    }

    @Test
    void advanceStage_fromConfirm_throwsInvalidStageTransitionWithoutSaving() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertErrorCode(() -> projectService.advanceStage(PROJECT_ID), ErrorCode.INVALID_STAGE_TRANSITION);

        assertThat(project.getStep().getStage()).isEqualTo(ProjectStage.CONFIRM);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService);
    }

    @Test
    void advanceStage_atFinalStage_throwsInvalidStageTransition() {
        Project project = buildProject(PROJECT_ID, ProjectStage.HANDOVER);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.advanceStage(PROJECT_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_STAGE_TRANSITION);
    }

    @Test
    void advanceStage_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.advanceStage(UNKNOWN_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void advanceStage_logsActivity() {
        Project project = buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.advanceStage(PROJECT_ID);

        verify(projectActivityService).record(eq(project), any(), eq("Stage advanced to Confirmation"));
    }

    // -------------------------------------------------------------------------
    // assignLead
    // -------------------------------------------------------------------------

    @Test
    void assignLead_validLead_assignsAndReturns() {
        User lead = User.builder().id(LEAD_ID).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));
        when(projectRepository.save(project)).thenReturn(project);

        ProjectSummaryResponse result = projectService.assignLead(PROJECT_ID, req);

        assertThat(project.getLead()).isEqualTo(lead);
        assertThat(result.getLeadName()).isEqualTo("Lead Person");
    }

    @Test
    void assignLead_leadNotFound_throwsUserNotFound() {
        UUID unknownLeadId = UUID.randomUUID();
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(unknownLeadId);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(userRepository.findById(unknownLeadId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.assignLead(PROJECT_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    @Test
    void assignLead_projectNotFound_throwsProjectNotFound() {
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.assignLead(UNKNOWN_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void assignLead_logsActivity() {
        User lead = User.builder().id(LEAD_ID).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.assignLead(PROJECT_ID, req);

        verify(projectActivityService).record(any(), any(), argThat((String a) -> a.contains("Lead assigned: Lead Person")));
    }

    @Test
    void assignLead_customerLead_throwsInvalidLeadAndChangesNothing() {
        User existing = User.builder().id(UUID.randomUUID()).email("old@example.com")
                .fullName("Old Lead").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
        User customerLead = User.builder().id(LEAD_ID).email("c@example.com")
                .fullName("Some Customer").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setLead(existing);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(customerLead));
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        assertErrorCode(() -> projectService.assignLead(PROJECT_ID, req), ErrorCode.INVALID_LEAD);

        assertThat(project.getLead()).isSameAs(existing);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService);
    }

    @Test
    void assignLead_adminLead_locksReloadsSavesAndRecordsActivity() {
        User lead = User.builder().id(LEAD_ID).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubAdvance(project);
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        projectService.assignLead(PROJECT_ID, req);

        assertLockedBeforeSave(project);
        assertThat(project.getLead()).isSameAs(lead);
        verify(projectActivityService).record(eq(project), any(), eq("Lead assigned: Lead Person"));
    }

    @Test
    void updateProject_legacyNonAdminLead_notRevalidated() {
        User legacy = User.builder().id(LEAD_ID).email("legacy@example.com")
                .fullName("Legacy Lead").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
        Project project = buildProjectWithSpecs();
        project.setLead(legacy);
        stubPriceDecision(project);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, new UpdateProjectRequest());

        assertThat(result).isNotNull();
        assertThat(project.getLead()).isSameAs(legacy);
        verify(userRepository, never()).findById(any());
    }

    // -------------------------------------------------------------------------
    // getAllProjects
    // -------------------------------------------------------------------------

    @Test
    void getAllProjects_returnsAllProjects() {
        Project p1 = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        Project p2 = buildProject(PROJECT_ID_2, ProjectStage.BUILD);
        when(projectRepository.findAll()).thenReturn(List.of(p1, p2));

        List<ProjectSummaryResponse> result = projectService.getAllProjects();

        assertThat(result).hasSize(2);
    }

    @Test
    void getAllProjects_noProjects_returnsEmptyList() {
        when(projectRepository.findAll()).thenReturn(Collections.emptyList());

        List<ProjectSummaryResponse> result = projectService.getAllProjects();

        assertThat(result).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void getAllProjects_withStage_queriesByTheStagesStepsOnly(ProjectStage stage) {
        Project p = buildProject(PROJECT_ID, stage);
        when(projectRepository.findAllByStepIn(stage.steps())).thenReturn(List.of(p));

        List<ProjectSummaryResponse> result = projectService.getAllProjects(stage);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getStep().getStage()).isEqualTo(stage);
        assertThat(result.get(0).getProgress()).isEqualTo(stage.getProgress());
        verify(projectRepository).findAllByStepIn(stage.steps());
        verify(projectRepository, never()).findAll();
    }

    @Test
    void getAllProjects_withStage_noMatch_returnsEmptyList() {
        when(projectRepository.findAllByStepIn(ProjectStage.HANDOVER.steps())).thenReturn(Collections.emptyList());

        assertThat(projectService.getAllProjects(ProjectStage.HANDOVER)).isEmpty();
    }

    @Test
    void getAllProjects_nullStage_returnsAllWithoutFilter() {
        when(projectRepository.findAll()).thenReturn(List.of(
                buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS), buildProject(PROJECT_ID_2, ProjectStage.BUILD)));

        assertThat(projectService.getAllProjects(null)).hasSize(2);
        verify(projectRepository, never()).findAllByStepIn(any());
    }

    // -------------------------------------------------------------------------
    // summary step mapping
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void getAllProjects_mapsStepAndProgressToSummary(ProjectStep step) {
        when(projectRepository.findAll()).thenReturn(List.of(buildProjectAt(step)));

        ProjectSummaryResponse summary = projectService.getAllProjects().get(0);

        assertThat(summary.getStep()).isEqualTo(step);
        assertThat(summary.getProgress()).isEqualTo(step.getStage().getProgress());
    }

    @Test
    void getMyProjects_mapsEachProjectsOwnStep() {
        Project estimating = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        Project signed = buildProject(PROJECT_ID_2, ProjectStage.BUILD);
        signed.setStep(ProjectStep.BUILD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(estimating, signed));

        List<ProjectSummaryResponse> result = projectService.getMyProjects();

        assertThat(result).extracting(ProjectSummaryResponse::getStep)
                .containsExactly(ProjectStep.CONFIRM_PRICE_ESTIMATING, ProjectStep.BUILD);
    }

    // -------------------------------------------------------------------------
    // setPrice
    // -------------------------------------------------------------------------

    @Test
    void setPrice_setsPriceWaitingConfirmation_withoutCreatingInvoice() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("3000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo("3000");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void setPrice_afterReEstimateRequest_revisesPriceAndWaitsForConfirmationAgain() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        project.setPrice(new BigDecimal("3000"));
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo("2500");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        verify(projectActivityService).record(any(), any(), argThat((String a) -> a.startsWith("Revised the project cost estimate")));
    }

    @Test
    void setPrice_alreadyConfirmed_throwsPriceAlreadyConfirmed() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        project.setPrice(new BigDecimal("3000"));
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.setPrice(PROJECT_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRICE_ALREADY_CONFIRMED);
        verify(projectRepository, never()).save(any(Project.class));
    }

    @Test
    void setPrice_whileWaitingConfirmation_revisesPriceAndKeepsStep() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("3500"));
        stubAdvance(project);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo("3500");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING",
            "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
            "CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void setPrice_priceLockedStep_throwsPriceAlreadyConfirmed(ProjectStep step) {
        assertSetPriceRejected(buildPricedProject(step), ErrorCode.PRICE_ALREADY_CONFIRMED);
    }

    @Test
    void setPrice_atRequirementAnalysis_throwsInvalidStep() {
        assertSetPriceRejected(buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS),
                ErrorCode.INVALID_STEP);
    }

    @Test
    void setPrice_projectNotFound_throwsProjectNotFound() {
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("1000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.setPrice(UNKNOWN_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void setPrice_logsActivity() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("1500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        verify(projectActivityService).record(any(), any(), argThat((String a) -> a.startsWith("Estimated the project cost at")));
    }

    // -------------------------------------------------------------------------
    // submitPriceDecision
    // -------------------------------------------------------------------------

    @Test
    void submitPriceDecision_confirm_setsConfirmAndCreatesDepositInvoice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        verify(invoiceRepository).save(argThat(inv ->
                inv.getKind() == InvoiceKind.DEPOSIT
                        && "INV-2026-0001".equals(inv.getInvoiceNumber())
                && inv.getAmount().compareTo(new BigDecimal("1500")) == 0));
        verify(eventPublisher).publishEvent(new ContractGenerationRequestedEvent(PROJECT_ID));
    }

    @Test
    void submitPriceDecision_confirm_depositInvoiceIsDueIn15Days() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");
        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        ArgumentCaptor<Invoice> invoice = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(invoice.capture());
        // UTC wall time of the injected clock + 15 days
        assertThat(invoice.getValue().getDueAt()).isEqualTo(LocalDateTime.of(2026, 12, 28, 2, 0));
    }

    @Test
    void createProject_storesTrimmedName() {
        CreateProjectRequest req = buildCreateRequest();
        req.setName("  Padded Shop \t");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository, atLeastOnce()).save(argThat(p -> "Padded Shop".equals(p.getName())));
    }

    @Test
    void updateProject_storesTrimmedName() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("  Renamed  ");

        projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getName()).isEqualTo("Renamed");
    }

    @ParameterizedTest
    @CsvSource({
            "CONFIRMED, 'Confirmed the price estimate of USD 3,000.00'",
            "RE_ESTIMATE, 'Requested a re-estimate of the price USD 3,000.00'"
    })
    void submitPriceDecision_usdProject_logsTheEnglishAmount(PriceDecision decision, String text) {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        project.setBudgetCurrency(BudgetCurrency.USD);
        stubPriceDecision(project);

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(decision));

        verify(projectActivityService).record(project, customer, text);
    }

    @Test
    void submitPriceDecision_reEstimate_setsReEstimateWithoutInvoice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.RE_ESTIMATE));

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        verify(invoiceRepository, never()).save(any(Invoice.class));
        verify(projectActivityService).record(any(), any(), argThat((String a) -> a.startsWith("Requested a re-estimate")));
        // US-47: only the admin re-estimate notification, no contract generation
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof com.orivo.OS.dto.event.NotificationEvent ne
                && ne.types().equals(java.util.List.of(
                        com.orivo.OS.entity.enums.NotificationType.ADMIN_RE_ESTIMATE_REQUESTED))));
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    void submitPriceDecision_atRequirementAnalysis_throwsPriceNotAwaitingConfirmation() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);
    }

    @Test
    void submitPriceDecision_missingOrUnknownDecision_throwsInvalidStatus() {
        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(null)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = "CONFIRM_PRICE_WAITING_CONFIRMATION")
    void submitPriceDecision_anyOtherStep_isRejectedWithoutSideEffects(ProjectStep step) {
        Project project = buildPricedProject(step);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertErrorCode(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED)),
                ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);

        assertThat(project.getStep()).isEqualTo(step);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(invoiceRepository, projectActivityService, eventPublisher);
    }

    @Test
    void submitPriceDecision_locksAndRefreshesRowBeforeSaving() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.RE_ESTIMATE));

        InOrder order = inOrder(projectRepository, entityManager);
        order.verify(projectRepository).findById(PROJECT_ID);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(projectRepository).save(project);
    }

    @Test
    void submitPriceDecision_staleStepReloadedByRefresh_isRejectedWithoutSecondInvoice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        // a concurrent request confirmed first: the reload brings in its committed step
        doAnswer(invocation -> {
            project.setStep(ProjectStep.CONFIRM_CONTRACT_GENERATING);
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);

        assertErrorCode(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED)),
                ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);

        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(invoiceRepository, projectActivityService, eventPublisher);
    }

    @Test
    void submitPriceDecision_projectNotFound_doesNotLock() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertErrorCode(() -> projectService.submitPriceDecision(UNKNOWN_ID, buildDecision(PriceDecision.CONFIRMED)),
                ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(entityManager);
    }

    // -------------------------------------------------------------------------
    // price range (setPrice)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"9999999999.99", "9999999999.994", "0.01", "0.005"})
    void setPrice_atColumnLimit_isAccepted(String price) {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        project.setBudgetCurrency(BudgetCurrency.USD);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal(price));

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo(new BigDecimal(price).setScale(2, RoundingMode.HALF_UP));
        verify(projectRepository).save(project);
    }

    @ParameterizedTest
    @ValueSource(strings = {"10000000000", "9999999999.995", "1E+20"})
    void setPrice_beyondColumnLimit_throwsPriceOutOfRangeBeforeAnyLookup(String price) {
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal(price));

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.PRICE_OUT_OF_RANGE);

        verifyNoInteractions(userRepository, projectRepository, projectActivityService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1", "0.004", "0.0049", "-0.005", "-9999999999.99", "-10000000000"})
    void setPrice_notPositiveAfterRounding_throwsPriceNotPositiveBeforeAnyLookup(String price) {
        assertPriceNotPositive(new BigDecimal(price));
    }

    @Test
    void setPrice_nullPrice_throwsPriceNotPositiveBeforeAnyLookup() {
        assertPriceNotPositive(null);
    }

    @Test
    void setPrice_emptyJsonBody_throwsInvalidDevelopmentDaysFirst() throws Exception {
        SetPriceRequest req = new ObjectMapper().readValue("{}", SetPriceRequest.class);

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.INVALID_DEVELOPMENT_DAYS);

        verifyNoInteractions(userRepository, projectRepository, projectActivityService);
    }

    @Test
    void priceNotPositive_isBadRequest() {
        assertThat(ErrorCode.PRICE_NOT_POSITIVE.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private void assertPriceNotPositive(BigDecimal price) {
        SetPriceRequest req = priceRequest();
        req.setPrice(price);

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.PRICE_NOT_POSITIVE);

        verifyNoInteractions(userRepository, projectRepository, projectActivityService);
    }

    // -------------------------------------------------------------------------
    // development days (US-40)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"5.5", "5.0", "0", "-1", "3651"})
    void setPrice_invalidDevelopmentDays_isRejectedBeforeAnyLookup(BigDecimal days) {
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("1000"));
        req.setDevelopmentDays(days);

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.INVALID_DEVELOPMENT_DAYS);

        verifyNoInteractions(userRepository, projectRepository, projectActivityService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"price\":1000}", "{\"price\":1000,\"developmentDays\":null}",
            "{\"price\":1000,\"developmentDays\":5.5}", "{\"price\":1000,\"developmentDays\":5.0}"})
    void setPrice_invalidDevelopmentDaysJson_isNotTruncatedAndIsRejected(String json) throws Exception {
        SetPriceRequest req = new ObjectMapper().readValue(json, SetPriceRequest.class);

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.INVALID_DEVELOPMENT_DAYS);

        verifyNoInteractions(userRepository, projectRepository, projectActivityService);
    }

    @Test
    void setPrice_invalidDaysAndInvalidPrice_reportsDaysFirst() {
        SetPriceRequest req = new SetPriceRequest();

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.INVALID_DEVELOPMENT_DAYS);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3650})
    void setPrice_boundaryDays_savesPriceAndDaysTogether(int days) {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("1000"));
        req.setDevelopmentDays(BigDecimal.valueOf(days));

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getDevelopmentDays()).isEqualTo(days);
        assertThat(project.getPrice()).isEqualByComparingTo("1000");
        verify(projectRepository).save(project);
        verify(projectActivityService).record(project, customer,
                "Estimated the project cost at VND 1,000 with " + days + " development days");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_PRICE_RE_ESTIMATE"})
    void setPrice_reEstimate_overwritesDaysAndRecordsRevision(ProjectStep step) {
        Project project = buildPricedProject(step);
        project.setDevelopmentDays(10);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));
        req.setDevelopmentDays(new BigDecimal("45"));

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getDevelopmentDays()).isEqualTo(45);
        verify(projectActivityService).record(project, customer,
                "Revised the project cost estimate to VND 2,500 with 45 development days");
    }

    @ParameterizedTest
    @ValueSource(ints = 30)
    @NullSource
    void getProjectById_mapsDevelopmentDays(Integer days) {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        project.setDevelopmentDays(days);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(projectService.getProjectById(PROJECT_ID).getDevelopmentDays()).isEqualTo(days);
    }

    // -------------------------------------------------------------------------
    // resolveFlag
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "REQUIREMENT_ANALYSIS, 0, null",
            "CONFIRM_PRICE_ESTIMATING, 0, REVIEW",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 0, REVIEW",
            "CONFIRM_PRICE_RE_ESTIMATE, 0, REVIEW",
            "CONFIRM_PRICE_CONFIRMED, 0, UNPAID",
            "CONFIRM_CONTRACT_GENERATING, 0, UNPAID",
            "CONFIRM_PRICE_CONFIRMED, 100, REVIEW",
            "BUILD, 0, UNPAID",
            "HANDOVER, 0, UNPAID",
            "HANDOVER, 100, null",
            "BUILD, 100, null"
    })
    void resolveFlag_dependsOnStepAndPayment(ProjectStep step, BigDecimal paid, ProjectFlag expected) {
        Project project = buildProjectAt(step);
        project.setPaid(paid);

        assertThat(flagOf(project)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "500, 500, UNPAID",
            "600, 500, null",
            "500, null, null",
            "null, null, UNPAID"
    })
    void resolveFlag_unpaidIgnoresPaidChangeRequestDeposits(BigDecimal paid, BigDecimal crPaid,
                                                            ProjectFlag expected) {
        Project project = buildProjectAt(ProjectStep.BUILD);
        project.setPaid(paid);
        project.setCrPaid(crPaid);

        assertThat(flagOf(project)).isEqualTo(expected);
    }

    @Test
    void getAllProjectsAndDetail_exposeCrPaidNeverNull() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setCrPaid(null);
        when(projectRepository.findAll()).thenReturn(List.of(project));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(projectService.getAllProjects().get(0).getCrPaid()).isEqualByComparingTo("0");
        project.setCrPaid(new BigDecimal("75"));
        assertThat(projectService.getAllProjects().get(0).getCrPaid()).isEqualByComparingTo("75");
        assertThat(projectService.getProjectById(PROJECT_ID).getCrPaid()).isEqualByComparingTo("75");
    }

    @Test
    void resolveFlag_pastDueDate_isOverdueBeforeAnyOtherFlag() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        project.setDueDate(TODAY.minusDays(1));

        assertThat(flagOf(project)).isEqualTo(ProjectFlag.OVERDUE);
    }

    @Test
    void resolveFlag_dueToday_isNotOverdue() {
        Project project = buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS);
        project.setDueDate(TODAY);

        assertThat(flagOf(project)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            // 00:30 on 01/01 in Vietnam: 31/12 is past although the UTC date is still 31/12
            "2026-12-31T17:30:00Z, 2026-12-31, true",
            "2026-12-31T16:59:59Z, 2026-12-31, false",
            "2026-12-13T02:00:00Z, 2026-12-13, false"
    })
    void resolveFlag_overdueUsesVietnamBusinessDate(String now, LocalDate dueDate, boolean overdue) {
        when(clock.instant()).thenReturn(Instant.parse(now));
        Project project = buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS);
        project.setDueDate(dueDate);

        assertThat(flagOf(project)).isEqualTo(overdue ? ProjectFlag.OVERDUE : null);
    }

    @Test
    void getAllProjects_returnsCreatedAtAsUtcInstant() {
        Project project = buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS);
        project.setCreatedAt(LocalDateTime.of(2026, 12, 13, 5, 4, 3, 123_456_000));
        when(projectRepository.findAll()).thenReturn(List.of(project));

        assertThat(projectService.getAllProjects().get(0).getCreatedAt())
                .isEqualTo(Instant.parse("2026-12-13T05:04:03.123456Z"));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    void resolveFlag_inactiveProject_hasNoFlag(ProjectStatus status) {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        project.setDueDate(TODAY.minusDays(1));
        project.setStatus(status);

        assertThat(flagOf(project)).isNull();
    }

    // -------------------------------------------------------------------------
    // updateProject
    // -------------------------------------------------------------------------

    @Test
    void updateProject_appliesOnlyNonNullFields() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Renamed");
        req.setFeatures(List.of(" Blog ", "Online booking", "", "Blog"));
        req.setNda(true);
        req.setDueDate(LocalDate.of(2026, 12, 31));

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getName()).isEqualTo("Renamed");
        assertThat(project.getFeatures()).containsExactly("Blog", "Online booking");
        assertThat(project.getNda()).isTrue();
        assertThat(project.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(project.getEntity().getName()).isEqualTo("Test Company");
        assertThat(project.getBudget()).isEqualByComparingTo("2000");
        assertThat(project.getStep().getStage()).isEqualTo(ProjectStage.REQUIREMENTS);
        verify(projectActivityService).record(eq(project), any(), eq("Project details updated"), eq(List.of(
                new ActivityFieldChange("name", "Test Project", "Renamed"),
                new ActivityFieldChange("features", null, "Blog, Online booking"),
                new ActivityFieldChange("nda", "false", "true"),
                new ActivityFieldChange("dueDate", null, "2026-12-31"))));
    }

    @Test
    void updateProject_sameValues_recordsNoActivity() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Test Project");
        req.setBudget(new BigDecimal("2000.00"));

        projectService.updateProject(PROJECT_ID, req);

        verifyNoInteractions(projectActivityService);
    }

    @Test
    void updateProject_links_mergesOnlyNonNullKeys() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setLinks(ProjectLinks.builder()
                .designLink("https://figma.com/old")
                .repoLink("https://github.com/old")
                .build());
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setLinks(ProjectLinks.builder().repoLink("https://github.com/new").boardLink("https://jira.example.com/board/1").build());

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getLinks().getDesignLink()).isEqualTo("https://figma.com/old");
        assertThat(result.getLinks().getRepoLink()).isEqualTo("https://github.com/new");
        assertThat(result.getLinks().getBoardLink()).isEqualTo("https://jira.example.com/board/1");
        assertThat(result.getLinks().getDocumentsLink()).isNull();
    }

    @Test
    void updateProject_entityInfo_mergesOnlyNonNullFields() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityName("New Company");
        req.setEntityTaxId("0312345678");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityName()).isEqualTo("New Company");
        assertThat(result.getEntityTaxId()).isEqualTo("0312345678");
        assertThat(result.getEntityType()).isEqualTo(EntityType.small);
        assertThat(result.getEntityPhone()).isEqualTo("+84901234567");
        assertThat(result.getEntityEmail()).isNull();
    }

    @Test
    void getProjectById_projectWithoutEntityInfo_returnsNullEntityFields() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setEntity(null);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getEntityType()).isNull();
        assertThat(result.getEntityName()).isNull();
    }

    @Test
    void createProject_storesEntityInfoAsJson() {
        CreateProjectRequest req = buildCreateRequest();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository, atLeastOnce()).save(argThat(p -> p.getEntity() != null
                && p.getEntity().getType() == EntityType.small
                && "Test Company".equals(p.getEntity().getName())
                && "+84901234567".equals(p.getEntity().getPhone())
                && p.getEntity().getEmail() == null));
    }

    @Test
    void updateProjectLinks_projectWithoutLinks_setsProvidedKeys() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);
        ProjectLinks req = ProjectLinks.builder().designLink("https://figma.com/new").build();

        ProjectDetailResponse result = projectService.updateProjectLinks(PROJECT_ID, req);

        assertThat(project.getLinks().getDesignLink()).isEqualTo("https://figma.com/new");
        assertThat(result.getLinks().getRepoLink()).isNull();
        verify(projectActivityService).record(eq(project), any(), eq("Project links updated"));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = {"TIME_MATERIAL", "RETAINER"})
    void updateProject_unsupportedContractType_throwsInvalidContractType(ProjectContractType type) {
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setContractType(type);

        assertThatThrownBy(() -> projectService.updateProject(PROJECT_ID, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CONTRACT_TYPE);
        verify(projectRepository, never()).save(any(Project.class));
    }

    @Test
    void updateProject_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.updateProject(UNKNOWN_ID, new UpdateProjectRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // entity position (US-33)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(value = {"'  Director  ',Director", "'   ',null", "'',null", "null,null"}, nullValues = "null")
    void createProject_storesNormalisedUserPosition(String raw, String expected) {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityUserPosition(raw);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getEntity().getUserPosition()).isEqualTo(expected);
    }

    @Test
    void createProject_onlyUserPosition_keepsEntityInfo() {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityType(null);
        req.setEntityName(null);
        req.setEntityPhone(null);
        req.setEntityUserPosition("a".repeat(255));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository, atLeastOnce()).save(argThat(p -> p.getEntity() != null
                && "a".repeat(255).equals(p.getEntity().getUserPosition())));
    }

    @Test
    void createProject_userPositionTooLong_savesNothing() {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityUserPosition("a".repeat(256));

        assertThatThrownBy(() -> projectService.createProject(req, null))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(projectRepository, storageService, projectActivityService, chatService);
    }

    @Test
    void updateProject_userPosition_isTrimmedStoredAndTracked() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        ProjectEntityInfo original = project.getEntity();
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityUserPosition("  Director ");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityUserPosition()).isEqualTo("Director");
        assertThat(result.getEntityName()).isEqualTo("Test Company");
        assertThat(project.getEntity()).isNotSameAs(original);
        verify(projectActivityService).record(eq(project), any(), eq("Project details updated"),
                eq(List.of(new ActivityFieldChange("entity.userPosition", null, "Director"))));
    }

    @Test
    void updateProject_nullUserPosition_keepsStoredValue() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setUserPosition("Director");
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityName("New Company");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityUserPosition()).isEqualTo("Director");
        assertThat(result.getEntityName()).isEqualTo("New Company");
    }

    @Test
    void updateProject_blankUserPosition_clearsOnlyPosition() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setUserPosition("Director");
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityUserPosition("   ");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityUserPosition()).isNull();
        assertThat(result.getEntityName()).isEqualTo("Test Company");
        verify(projectActivityService).record(eq(project), any(), eq("Project details updated"),
                eq(List.of(new ActivityFieldChange("entity.userPosition", "Director", null))));
    }

    @Test
    void updateProject_clearingTheOnlyEntityValue_nullsEntity() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setEntity(ProjectEntityInfo.builder().userPosition("Director").build());
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityUserPosition("");

        projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getEntity()).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"' ',null", "Director,Director"}, nullValues = "null")
    void updateProject_userPositionOnProjectWithoutEntity(String raw, String expected) {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setEntity(null);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityUserPosition(raw);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityUserPosition()).isEqualTo(expected);
        assertThat(project.getEntity() == null).isEqualTo(expected == null);
    }

    @Test
    void updateProject_userPositionTooLong_loadsAndSavesNothing() {
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Renamed");
        req.setEntityUserPosition("a".repeat(256));

        assertThatThrownBy(() -> projectService.updateProject(PROJECT_ID, req))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(projectRepository, projectActivityService);
    }

    // -------------------------------------------------------------------------
    // entity rules: optional phone, address required unless individual, no position for individual (2026-12-19)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(value = {"null", "''", "'   '"}, nullValues = "null")
    void createProject_blankPhone_isStoredAsNull(String phone) {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityPhone(phone);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository).save(argThat(p -> p.getEntity() != null && p.getEntity().getPhone() == null));
    }

    @ParameterizedTest
    @CsvSource(value = {"small,null", "small,''", "household,'  '", "large,null"}, nullValues = "null")
    void createProject_nonIndividualWithoutAddress_throwsAndSavesNothing(EntityType type, String address) {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityType(type);
        req.setEntityAddress(address);

        FieldValidationException ex = org.junit.jupiter.api.Assertions.assertThrows(FieldValidationException.class,
                () -> projectService.createProject(req, null));

        assertThat(ex.getFieldErrors()).containsOnlyKeys("entityAddress");
        verify(projectRepository, never()).save(any());
    }

    @Test
    void createProject_individualWithoutAddress_isAccepted() {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityType(EntityType.individual);
        req.setEntityAddress(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository).save(any(Project.class));
    }

    @Test
    void createProject_individual_dropsUserPosition() {
        CreateProjectRequest req = buildCreateRequest();
        req.setEntityType(EntityType.individual);
        req.setEntityUserPosition("Director");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        projectService.createProject(req, null);

        verify(projectRepository).save(argThat(p -> p.getEntity().getUserPosition() == null));
    }

    @Test
    void updateProject_otherFieldsOnly_doesNotCheckAddress() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setAddress(null);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityName("New Company");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityName()).isEqualTo("New Company");
    }

    @Test
    void updateProject_switchToNonIndividualWithoutAddress_throws() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setType(EntityType.individual);
        project.getEntity().setAddress(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityType(EntityType.small);

        FieldValidationException ex = org.junit.jupiter.api.Assertions.assertThrows(FieldValidationException.class,
                () -> projectService.updateProject(PROJECT_ID, req));

        assertThat(ex.getFieldErrors()).containsOnlyKeys("entityAddress");
    }

    @Test
    void updateProject_clearAddressOfNonIndividual_throws() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityAddress(" ");

        FieldValidationException ex = org.junit.jupiter.api.Assertions.assertThrows(FieldValidationException.class,
                () -> projectService.updateProject(PROJECT_ID, req));

        assertThat(ex.getFieldErrors()).containsOnlyKeys("entityAddress");
    }

    @Test
    void updateProject_switchToNonIndividualWithAddress_isAccepted() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setType(EntityType.individual);
        project.getEntity().setAddress(null);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityType(EntityType.small);
        req.setEntityAddress("5 New Road");

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityAddress()).isEqualTo("5 New Road");
    }

    @Test
    void updateProject_switchToIndividual_dropsStoredPosition() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.getEntity().setUserPosition("Director");
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setEntityType(EntityType.individual);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getEntityUserPosition()).isNull();
    }

    // -------------------------------------------------------------------------
    // feature specs / non-functional requirements (US-34)
    // -------------------------------------------------------------------------

    @Test
    void updateProject_specLists_replaceWholeListInOrderAndRecordCounts() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setFeatureSpecs(new ArrayList<>(List.of(new FeatureSpec("Old", null, null))));
        List<FeatureSpec> storedBefore = project.getFeatureSpecs();
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setFeatureSpecs(List.of(new FeatureSpec(" Second ", "d\n d\u00f2ng", null),
                new FeatureSpec("First", null, "a")));
        req.setNonFunctional(List.of(new NonFunctionalRequirement("Speed", "r", "t")));

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getFeatureSpecs()).isNotSameAs(storedBefore).containsExactly(
                new FeatureSpec("Second", "d\n d\u00f2ng", null), new FeatureSpec("First", null, "a"));
        assertThat(result.getFeatureSpecs()).containsExactlyElementsOf(project.getFeatureSpecs());
        assertThat(result.getNonFunctional()).containsExactly(new NonFunctionalRequirement("Speed", "r", "t"));
        assertThat(project.getFeatures()).isEmpty();
        verify(projectActivityService).record(eq(project), any(), eq("Project details updated"), eq(List.of(
                new ActivityFieldChange("featureSpecs", "1 entry", "2 entries"),
                new ActivityFieldChange("nonFunctional", "0 entries", "1 entry"))));
    }

    @Test
    void updateProject_nullSpecLists_keepStoredLists() {
        Project project = buildProjectWithSpecs();
        stubPriceDecision(project);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, new UpdateProjectRequest());

        assertThat(result.getFeatureSpecs()).containsExactly(new FeatureSpec("F", null, null));
        assertThat(result.getNonFunctional()).containsExactly(new NonFunctionalRequirement("N", null, null));
        verifyNoInteractions(projectActivityService);
    }

    @Test
    void updateProject_emptySpecList_clearsOnlyThatList() {
        Project project = buildProjectWithSpecs();
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setFeatureSpecs(List.of());

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getFeatureSpecs()).isEmpty();
        assertThat(result.getNonFunctional()).hasSize(1);
        verify(projectActivityService).record(eq(project), any(), eq("Project details updated"),
                eq(List.of(new ActivityFieldChange("featureSpecs", "1 entry", "0 entries"))));
    }

    @Test
    void updateProject_sameSpecLists_recordsNoActivity() {
        Project project = buildProjectWithSpecs();
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setFeatureSpecs(List.of(new FeatureSpec("F", null, null)));
        req.setNonFunctional(List.of(new NonFunctionalRequirement("N", null, null)));

        projectService.updateProject(PROJECT_ID, req);

        verifyNoInteractions(projectActivityService);
    }

    @Test
    void updateProject_invalidSpecs_loadsAndSavesNothing() {
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Renamed");
        req.setFeatureSpecs(List.of(new FeatureSpec("ok", null, null)));
        req.setNonFunctional(List.of(new NonFunctionalRequirement(" ", null, null)));

        assertErrorCode(() -> projectService.updateProject(PROJECT_ID, req), ErrorCode.INVALID_PROJECT_SPECS);

        verifyNoInteractions(projectRepository, projectActivityService);
    }

    @Test
    void getProjectById_nullStoredSpecLists_returnsEmptyArrays() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setFeatureSpecs(null);
        project.setNonFunctional(null);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getFeatureSpecs()).isNotNull().isEmpty();
        assertThat(result.getNonFunctional()).isNotNull().isEmpty();
    }

    private Project buildProjectWithSpecs() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setFeatureSpecs(new ArrayList<>(List.of(new FeatureSpec("F", null, null))));
        project.setNonFunctional(new ArrayList<>(List.of(new NonFunctionalRequirement("N", null, null))));
        return project;
    }

    // -------------------------------------------------------------------------
    // reference uploads (private bucket keys)
    // -------------------------------------------------------------------------

    @Test
    void addProjectReferences_uploadsUnderProjectReferenceKeyAndStoresIt() throws IOException {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        MockMultipartFile file = new MockMultipartFile("files", "mock.up.png", "image/png", PNG_BYTES);
        stubReferenceUpload();

        projectService.addProjectReferences(PROJECT_ID, List.of(file));

        assertReferenceStoredUnderPrivateKey(file);
    }

    @Test
    void createProject_withFile_uploadsUnderProjectReferenceKey() throws IOException {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> {
            Project project = inv.getArgument(0);
            project.setId(PROJECT_ID);
            return project;
        });
        MockMultipartFile file = new MockMultipartFile("files", "brief.pdf", "application/pdf", PDF_BYTES);
        stubReferenceUpload();

        projectService.createProject(buildCreateRequest(), List.of(file));

        assertReferenceStoredUnderPrivateKey(file);
    }

    @Test
    void addProjectReferences_uploadIoFailure_throwsFileUploadFailed() throws IOException {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(storageService.uploadWithKey(any(), anyString(), anyString())).thenThrow(new IOException("boom"));
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.FILE_UPLOAD_FAILED);

        verify(projectReferenceRepository, never()).save(any());
    }


    private static final byte[] PNG_BYTES = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10};
    private static final byte[] PDF_BYTES = "%PDF-1.7\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    @Test
    void addProjectReferences_jpegBytesDeclaredPng_rejectedNothingStored() throws IOException {
        stubProjectLookup();
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", JPEG_BYTES);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
        verify(projectReferenceRepository, never()).save(any());
    }

    @Test
    void addProjectReferences_pdfBytesDeclaredPng_rejected() throws IOException {
        stubProjectLookup();
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PDF_BYTES);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
    }

    @Test
    void addProjectReferences_pngBytesRenamedPdfDeclaredPdf_rejected() throws IOException {
        stubProjectLookup();
        MockMultipartFile file = new MockMultipartFile("files", "a.pdf", "application/pdf", PNG_BYTES);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
    }

    @Test
    void addProjectReferences_textRenamedPng_rejected() throws IOException {
        stubProjectLookup();
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", "MZ not an image".getBytes());

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
    }

    @Test
    void addProjectReferences_nullDeclaredContentType_rejected() throws IOException {
        stubProjectLookup();
        MockMultipartFile file = new MockMultipartFile("files", "a.png", null, PNG_BYTES);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(file)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
    }

    @Test
    void addProjectReferences_jpegDeclaredImageJpg_storedAsJpgWithCanonicalContentType() throws IOException {
        stubProjectLookup();
        stubReferenceUpload();
        MockMultipartFile file = new MockMultipartFile("files", "photo.jpeg", "image/jpg", JPEG_BYTES);

        projectService.addProjectReferences(PROJECT_ID, List.of(file));

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).uploadWithKey(eq(file), key.capture(), eq("image/jpeg"));
        assertThat(key.getValue()).endsWith(".jpg");
        verify(projectReferenceRepository).save(argThat(ref -> "image".equals(ref.getKind())));
    }

    @Test
    void addProjectReferences_pdf_kindPdfAndSanitisedName() throws IOException {
        stubProjectLookup();
        stubReferenceUpload();
        MockMultipartFile file = new MockMultipartFile("files", "..\\..\\x/brief\u0007  v2.pdf", "application/pdf", PDF_BYTES);

        projectService.addProjectReferences(PROJECT_ID, List.of(file));

        verify(storageService).uploadWithKey(eq(file), anyString(), eq("application/pdf"));
        verify(projectReferenceRepository).save(argThat(ref ->
                "pdf".equals(ref.getKind()) && "brief v2.pdf".equals(ref.getName())));
    }

    @Test
    void createProject_invalidReference_nothingStoredNoProjectInserted() throws IOException {
        MockMultipartFile bad = new MockMultipartFile("files", "a.png", "image/png", JPEG_BYTES);

        assertErrorCode(() -> projectService.createProject(buildCreateRequest(), List.of(bad)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(projectRepository, never()).save(any());
        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
        verify(projectReferenceRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // empty / invalid reference parts (BUG-018, BUG-019)
    // -------------------------------------------------------------------------

    @Test
    void addProjectReferences_nullFiles_throwsNoFilesProvided() {
        assertNoFilesProvided(null);
    }

    @Test
    void addProjectReferences_emptyList_throwsNoFilesProvided() {
        assertNoFilesProvided(List.of());
    }

    @Test
    void addProjectReferences_onlyEmptyParts_throwsNoFilesProvided() {
        assertNoFilesProvided(Arrays.asList(emptyPart(), null, emptyPart()));
    }

    @Test
    void addProjectReferences_emptyPartNextToValidFile_throwsNoFilesProvided() {
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);

        // BUG-078: an empty part is rejected even next to a real file; nothing loaded or stored
        assertNoFilesProvided(Arrays.asList(file, emptyPart()));
    }

    @Test
    void addProjectReferences_emptyPngDeclaredPart_throwsNoFilesProvided() {
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);
        MockMultipartFile emptyPng = new MockMultipartFile("files", "empty.png", "image/png", new byte[0]);

        assertNoFilesProvided(Arrays.asList(emptyPng, file));
    }

    @Test
    void addProjectReferences_nullEntryNextToValidFile_uploadsValidOne() throws IOException {
        stubProjectLookup();
        stubReferenceUpload();
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);

        projectService.addProjectReferences(PROJECT_ID, Arrays.asList(null, file));

        assertReferenceStoredUnderPrivateKey(file);
        verify(storageService, times(1)).uploadWithKey(any(), anyString(), anyString());
    }

    @Test
    void createProject_emptyFilePart_throwsNoFilesProvidedAndStoresNothing() {
        MockMultipartFile emptyPng = new MockMultipartFile("files", "empty.png", "image/png", new byte[0]);

        assertErrorCode(() -> projectService.createProject(buildCreateRequest(), List.of(emptyPng)),
                ErrorCode.NO_FILES_PROVIDED);

        verifyNoInteractions(projectRepository, projectActivityService, storageService,
                projectReferenceRepository);
    }

    @Test
    void createProject_emptyPartNextToValidFile_throwsNoFilesProvidedAndStoresNothing() {
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);

        assertErrorCode(() -> projectService.createProject(buildCreateRequest(), List.of(file, emptyPart())),
                ErrorCode.NO_FILES_PROVIDED);

        verifyNoInteractions(projectRepository, projectActivityService, storageService,
                projectReferenceRepository);
    }

    @Test
    void addProjectReferences_badTypeSecondFile_uploadsNothing() throws IOException {
        stubProjectLookup();
        MockMultipartFile good = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);
        MockMultipartFile bad = new MockMultipartFile("files", "b.txt", "text/plain", "hello world".getBytes());

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(good, bad)),
                ErrorCode.INVALID_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
        verify(projectReferenceRepository, never()).save(any());
    }

    @Test
    void addProjectReferences_oversizeSecondFile_uploadsNothing() throws IOException {
        stubProjectLookup();
        MockMultipartFile good = new MockMultipartFile("files", "a.png", "image/png", PNG_BYTES);
        MultipartFile big = mock(MultipartFile.class);
        when(big.getSize()).thenReturn(20L * 1024 * 1024 + 1);

        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, List.of(good, big)),
                ErrorCode.FILE_TOO_LARGE);

        verify(storageService, never()).uploadWithKey(any(), anyString(), anyString());
        verify(projectReferenceRepository, never()).save(any());
    }

    private void assertNoFilesProvided(List<MultipartFile> files) {
        assertErrorCode(() -> projectService.addProjectReferences(PROJECT_ID, files),
                ErrorCode.NO_FILES_PROVIDED);
        verifyNoInteractions(storageService, projectReferenceRepository, projectRepository);
    }

    private MockMultipartFile emptyPart() {
        return new MockMultipartFile("files", "", "application/octet-stream", new byte[0]);
    }

    private void stubProjectLookup() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID))
                .thenReturn(Optional.of(buildProject(PROJECT_ID, ProjectStage.BUILD)));
    }

    private void stubReferenceUpload() throws IOException {
        when(storageService.uploadWithKey(any(), anyString(), anyString())).thenAnswer(inv -> inv.getArgument(1));
        when(projectReferenceRepository.save(any(ProjectReference.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void assertReferenceStoredUnderPrivateKey(MockMultipartFile file) throws IOException {
        String extension = file.getOriginalFilename().substring(file.getOriginalFilename().lastIndexOf('.'));
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).uploadWithKey(eq(file), key.capture(), anyString());
        assertThat(key.getValue()).matches("project/" + PROJECT_ID + "/reference/[0-9a-f-]{36}\\" + extension);
        verify(projectReferenceRepository).save(argThat(ref -> key.getValue().equals(ref.getUrl())));
        verify(storageService, never()).upload(any(), anyString());
    }

    // -------------------------------------------------------------------------
    // currency and money (US-32)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"EUR", "SGD", "AUD", "XYZ", "usd", "vnd", "", "   ", " VND ", "VND ", " USD", "USD\n"})
    void createProject_unsupportedCurrency_savesNothing(String currency) {
        CreateProjectRequest req = buildCreateRequest();
        req.setBudgetCurrency(currency);

        assertErrorCode(() -> projectService.createProject(req, null), ErrorCode.UNSUPPORTED_CURRENCY);

        verifyNoInteractions(projectRepository, projectActivityService, storageService);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"NULL, VND", "VND, VND", "USD, USD"})
    void createProject_storesCurrencyEvenWithoutBudget(String requested, BudgetCurrency expected) {
        CreateProjectRequest req = buildCreateRequest();
        req.setBudget(null);
        req.setBudgetCurrency(requested);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectSummaryResponse result = projectService.createProject(req, null);

        verify(projectRepository, atLeastOnce()).save(argThat(p -> p.getBudgetCurrency() == expected));
        assertThat(result.getCurrency()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"VND, USD", "VND, EUR", "VND, XYZ", "VND, ''", "USD, VND",
            "VND, ' VND '", "VND, 'VND '", "USD, ' USD'", "VND, vnd"})
    void updateProject_differentCurrency_isRejectedAndNothingSaved(BudgetCurrency stored, String requested) {
        assertCurrencyChangeRejected(stored, requested);
    }

    @Test
    void updateProject_nullStoredCurrency_countsAsVnd() {
        assertCurrencyChangeRejected(null, "USD");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"VND, VND", "USD, USD", "USD, NULL", "NULL, VND", "NULL, NULL"})
    void updateProject_sameOrOmittedCurrency_isAcceptedAndKept(BudgetCurrency stored, String requested) {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setBudgetCurrency(stored);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setBudgetCurrency(requested);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getBudgetCurrency()).isEqualTo(stored);
        assertThat(result.getCurrency()).isEqualTo(stored != null ? stored : BudgetCurrency.VND);
        verify(projectRepository).save(project);
    }

    @ParameterizedTest
    @ValueSource(strings = {"100.001", "100.5", "0.01", "9999999999.99"})
    void setPrice_vndWithDecimals_isRejected(String price) {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal(price));

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.PRICE_DECIMALS_NOT_ALLOWED);

        assertThat(project.getPrice()).isNull();
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "VND, 100.00, 100.00, VND 100",
            "NULL, 100.00, 100.00, VND 100",
            "USD, 100.25, 100.25, USD 100.25",
            "USD, 1234.567, 1234.57, 'USD 1,234.57'"
    })
    void setPrice_allowedDecimals_storesTwoDecimalsAndFormatsActivity(
            BudgetCurrency currency, String price, String stored, String text) {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        project.setBudgetCurrency(currency);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal(price));

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualTo(new BigDecimal(stored));
        verify(projectActivityService).record(project, customer, "Estimated the project cost at " + text + " with 30 development days");
    }

    @ParameterizedTest
    @CsvSource({"VND, 1000001, 500001, 500000", "USD, 100.25, 50.13, 50.12"})
    void submitPriceDecision_depositIsRoundedPerCurrency(
            BudgetCurrency currency, BigDecimal price, BigDecimal deposit, BigDecimal balance) {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        project.setBudgetCurrency(currency);
        project.setPrice(price);
        stubPriceDecision(project);
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        ArgumentCaptor<Invoice> invoice = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(invoice.capture());
        assertThat(invoice.getValue().getAmount()).isEqualByComparingTo(deposit);
        assertThat(price.subtract(invoice.getValue().getAmount())).isEqualByComparingTo(balance);
        assertThat(ProjectMoney.balanceOf(price, currency)).isEqualByComparingTo(balance);
    }

    private void assertCurrencyChangeRejected(BudgetCurrency stored, String requested) {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setBudgetCurrency(stored);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Renamed");
        req.setBudgetCurrency(requested);

        assertErrorCode(() -> projectService.updateProject(PROJECT_ID, req), ErrorCode.CURRENCY_NOT_CHANGEABLE);

        assertThat(project.getName()).isEqualTo("Test Project");
        assertThat(project.getBudgetCurrency()).isEqualTo(stored);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService);
    }

    // -------------------------------------------------------------------------
    // project row lock (BUG-025)
    // -------------------------------------------------------------------------

    @Test
    void setPrice_locksAndReloadsRowBeforeSaving() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));

        projectService.setPrice(PROJECT_ID, req);

        assertLockedBeforeSave(project);
    }

    @Test
    void setPrice_priceConfirmedMeanwhile_isConflictAndKeepsConfirmedPrice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        onLock(project, () -> project.setStep(ProjectStep.CONFIRM_CONTRACT_GENERATING));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), ErrorCode.PRICE_ALREADY_CONFIRMED);

        assertThat(ErrorCode.PRICE_ALREADY_CONFIRMED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(project.getPrice()).isEqualByComparingTo("3000");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService, invoiceRepository);
    }

    @Test
    void submitPriceDecision_repricedMeanwhile_confirmsAndInvoicesTheNewPrice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        onLock(project, () -> project.setPrice(new BigDecimal("5000")));
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        verify(invoiceRepository).save(argThat(inv -> inv.getAmount().compareTo(new BigDecimal("2500")) == 0));
    }

    @Test
    void submitPriceDecision_depositAlreadyExists_createsNoSecondInvoice() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceRepository.existsByProjectIdAndKindAndChangeRequestIsNull(PROJECT_ID, InvoiceKind.DEPOSIT)).thenReturn(true);

        ProjectDetailResponse result =
                projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        verify(invoiceRepository, never()).save(any(Invoice.class));
        verifyNoInteractions(invoiceNumberAllocator);
        InOrder order = inOrder(entityManager, invoiceRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(invoiceRepository).existsByProjectIdAndKindAndChangeRequestIsNull(PROJECT_ID, InvoiceKind.DEPOSIT);
    }

    @Test
    void advanceStage_locksAndReloadsRowBeforeSaving() {
        Project project = buildProjectAt(ProjectStep.BUILD);
        stubAdvance(project);

        projectService.advanceStage(PROJECT_ID);

        assertLockedBeforeSave(project);
    }

    @Test
    void advanceStage_checksTheStageReloadedUnderTheLock() {
        Project project = buildProjectAt(ProjectStep.BUILD);
        onLock(project, () -> project.setStep(ProjectStep.HANDOVER));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertErrorCode(() -> projectService.advanceStage(PROJECT_ID), ErrorCode.INVALID_STAGE_TRANSITION);

        verify(projectRepository, never()).save(any(Project.class));
    }

    @Test
    void assignLead_locksAndReloadsRowBeforeSaving() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubAdvance(project);
        User adminLead = User.builder().id(LEAD_ID).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(adminLead));
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        projectService.assignLead(PROJECT_ID, req);

        assertLockedBeforeSave(project);
    }

    @Test
    void updateProjectLinks_locksAndReloadsRowBeforeSaving() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);

        projectService.updateProjectLinks(PROJECT_ID, new ProjectLinks());

        assertLockedBeforeSave(project);
    }

    @Test
    void updateProject_locksAndReloadsRowBeforeSaving() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);

        projectService.updateProject(PROJECT_ID, new UpdateProjectRequest());

        assertLockedBeforeSave(project);
    }

    /** Simulates a concurrent commit that the locked reload brings into the entity. */
    private void onLock(Project project, Runnable concurrentChange) {
        doAnswer(invocation -> {
            concurrentChange.run();
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
    }

    private void assertLockedBeforeSave(Project project) {
        InOrder order = inOrder(projectRepository, entityManager);
        order.verify(projectRepository).findById(PROJECT_ID);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(projectRepository).save(project);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** A set-price request with valid development days; the price is left to the test. */
    private SetPriceRequest priceRequest() {
        SetPriceRequest req = new SetPriceRequest();
        req.setDevelopmentDays(new BigDecimal("30"));
        return req;
    }

    private Project buildPricedProject(ProjectStep step) {
        Project project = buildProjectAt(step);
        project.setPrice(new BigDecimal("3000"));
        return project;
    }

    private Project buildProjectAt(ProjectStep step) {
        Project project = buildProject(PROJECT_ID, step.getStage());
        project.setStep(step);
        return project;
    }

    private static ProjectStep firstStepOf(ProjectStage stage) {
        return switch (stage) {
            case REQUIREMENTS -> ProjectStep.REQUIREMENT_ANALYSIS;
            case CONFIRM -> ProjectStep.CONFIRM_PRICE_ESTIMATING;
            case BUILD -> ProjectStep.BUILD;
            case HANDOVER -> ProjectStep.HANDOVER;
        };
    }

    private void stubAdvance(Project project) {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
    }

    private void assertSetPriceRejected(Project project, ErrorCode expected) {
        BigDecimal priceBefore = project.getPrice();
        ProjectStep stepBefore = project.getStep();
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertErrorCode(() -> projectService.setPrice(PROJECT_ID, req), expected);

        assertThat(project.getPrice()).isEqualTo(priceBefore);
        assertThat(project.getDevelopmentDays()).isNull();
        assertThat(project.getStep()).isEqualTo(stepBefore);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    private void assertErrorCode(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private ProjectFlag flagOf(Project project) {
        when(projectRepository.findAll()).thenReturn(List.of(project));
        return projectService.getAllProjects().get(0).getFlag();
    }

    private void stubPriceDecision(Project project) {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectReferenceRepository.findByProject(project)).thenReturn(List.of());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project)).thenReturn(List.of());
    }

    private PriceConfirmationRequest buildDecision(PriceDecision status) {
        PriceConfirmationRequest req = new PriceConfirmationRequest();
        req.setStatus(status);
        return req;
    }

    private User buildCustomer() {
        return User.builder()
                .id(UUID.randomUUID())
                .email(EMAIL)
                .password("encoded")
                .fullName("Customer Name")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject(UUID id, ProjectStage stage) {
        return Project.builder()
                .id(id)
                .code("ORV-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .entity(ProjectEntityInfo.builder()
                        .type(EntityType.small)
                        .name("Test Company")
                        .phone("+84901234567")
                        .build())
                .timeline(ProjectTimeline.ORIVO_ESTIMATE)
                .contractType(ProjectContractType.FIXED_PRICE)
                .step(firstStepOf(stage))
                .status(ProjectStatus.ACTIVE)
                .budget(new BigDecimal("2000"))
                .budgetCurrency(BudgetCurrency.VND)
                .nda(false)
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .features(new ArrayList<>())
                .build();
    }

    private CreateProjectRequest buildCreateRequest() {
        CreateProjectRequest req = new CreateProjectRequest();
        req.setName("New Project");
        req.setType(ProjectType.WEBSITE);
        req.setDescription("A test project");
        req.setEntityType(EntityType.small);
        req.setEntityName("Test Company");
        req.setEntityPhone("+84901234567");
        req.setEntityAddress("1 Test Street");
        req.setTimeline(ProjectTimeline.ORIVO_ESTIMATE);
        req.setFeatures(List.of("Contact form"));
        req.setBudget(new BigDecimal("2000"));
        req.setContractType(ProjectContractType.FIXED_PRICE);
        return req;
    }

    // -------------------------------------------------------------------------
    // notification events (US-46, US-47)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "CONFIRM_PRICE_ESTIMATING, NULL, false",
            "CONFIRM_PRICE_RE_ESTIMATE, 3000, true",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 3000, true"
    })
    void setPrice_publishesPriceEstimatedWithRevisionFlag(ProjectStep step, BigDecimal oldPrice, String revision) {
        Project project = buildProjectAt(step);
        project.setPrice(oldPrice);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal("2500"));

        projectService.setPrice(PROJECT_ID, req);

        NotificationEvent event = onlyNotification(NotificationType.PRICE_ESTIMATED);
        assertThat(event.params()).containsOnlyKeys("amount", "currency", "developmentDays", "revision")
                .containsEntry("currency", "VND").containsEntry("developmentDays", "30")
                .containsEntry("revision", revision);
        assertThat(new BigDecimal(event.params().get("amount"))).isEqualByComparingTo("2500");
        assertThat(event.projectId()).isEqualTo(PROJECT_ID);
        assertThat(event.actorUserId()).isEqualTo(customer.getId());
        assertThat(event.dedupScope()).isEqualTo(event.eventId().toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"3000", "3000.00", "3000.0"})
    void setPrice_unchangedReSaveWhileWaiting_publishesNoNotification(String price) {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        project.setDevelopmentDays(30);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(new BigDecimal(price));

        projectService.setPrice(PROJECT_ID, req);

        verify(projectRepository).save(project);
        verify(eventPublisher, never()).publishEvent(any(NotificationEvent.class));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 3001,    30",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 3000,    31",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 3000,    NULL",
            "CONFIRM_PRICE_RE_ESTIMATE,          3000,    30"
    })
    void setPrice_realRevision_stillNotifies(ProjectStep step, BigDecimal newPrice, Integer previousDays) {
        Project project = buildPricedProject(step);
        project.setDevelopmentDays(previousDays);
        stubAdvance(project);
        SetPriceRequest req = priceRequest();
        req.setPrice(newPrice);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(onlyNotification(NotificationType.PRICE_ESTIMATED).params()).containsEntry("revision", "true");
    }

    @Test
    void createProject_publishesAdminProjectCreatedOncePerProject() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> {
            Project saved = inv.getArgument(0);
            saved.setId(PROJECT_ID);
            return saved;
        });

        projectService.createProject(buildCreateRequest(), null);

        NotificationEvent event = onlyNotification(NotificationType.ADMIN_PROJECT_CREATED);
        assertThat(event.projectId()).isEqualTo(PROJECT_ID);
        assertThat(event.actorUserId()).isEqualTo(customer.getId());
        assertThat(event.dedupKey(NotificationType.ADMIN_PROJECT_CREATED))
                .isEqualTo("ADMIN_PROJECT_CREATED:" + PROJECT_ID);
    }

    @Test
    void createProject_rejected_publishesNothing() {
        CreateProjectRequest req = buildCreateRequest();
        req.setBudgetCurrency("EUR");
        lenient().when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        assertErrorCode(() -> projectService.createProject(req, null), ErrorCode.UNSUPPORTED_CURRENCY);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void submitPriceDecision_confirm_publishesInvoiceCreatedAndAdminPriceConfirmed() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");
        UUID invoiceId = UUID.randomUUID();
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice invoice = inv.getArgument(0);
            invoice.setId(invoiceId);
            return invoice;
        });

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        List<NotificationEvent> events = notifications();
        assertThat(events).extracting(NotificationEvent::types).containsExactlyInAnyOrder(
                List.of(NotificationType.INVOICE_CREATED), List.of(NotificationType.ADMIN_PRICE_CONFIRMED));
        NotificationEvent created = ofType(events, NotificationType.INVOICE_CREATED);
        assertThat(created.params())
                .containsOnlyKeys("invoiceNumber", "invoiceKind", "amount", "currency", "dueDate")
                .containsEntry("invoiceNumber", "INV-2026-0001").containsEntry("invoiceKind", "DEPOSIT")
                .containsEntry("currency", "VND").containsEntry("dueDate", "2026-12-28");
        assertThat(new BigDecimal(created.params().get("amount"))).isEqualByComparingTo("1500");
        assertThat(created.invoiceId()).isEqualTo(invoiceId);
        assertThat(created.dedupKey(NotificationType.INVOICE_CREATED)).isEqualTo("INVOICE_CREATED:" + invoiceId);
        NotificationEvent admin = ofType(events, NotificationType.ADMIN_PRICE_CONFIRMED);
        assertThat(admin.params()).containsOnlyKeys("amount", "currency");
        assertThat(new BigDecimal(admin.params().get("amount"))).isEqualByComparingTo("3000");
        assertThat(admin.actorUserId()).isEqualTo(customer.getId());
    }

    @Test
    void submitPriceDecision_depositAlreadyExists_publishesNoInvoiceCreated() {
        Project project = buildPricedProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceRepository.existsByProjectIdAndKindAndChangeRequestIsNull(PROJECT_ID, InvoiceKind.DEPOSIT)).thenReturn(true);

        projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceDecision.CONFIRMED));

        onlyNotification(NotificationType.ADMIN_PRICE_CONFIRMED);
    }

    @Test
    void advanceStage_toHandover_publishesStageAdvanced() {
        stubAdvance(buildProjectAt(ProjectStep.BUILD));

        projectService.advanceStage(PROJECT_ID);

        NotificationEvent event = onlyNotification(NotificationType.STAGE_ADVANCED);
        assertThat(event.params()).isEqualTo(Map.of("stage", "HANDOVER"));
        assertThat(event.dedupKey(NotificationType.STAGE_ADVANCED))
                .isEqualTo("STAGE_ADVANCED:" + PROJECT_ID + ":HANDOVER");
    }

    @Test
    void advanceStage_toConfirm_publishesNothing() {
        stubAdvance(buildProjectAt(ProjectStep.REQUIREMENT_ANALYSIS));

        projectService.advanceStage(PROJECT_ID);

        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE, COMPLETED", "ACTIVE, CANCELLED", "ACTIVE, PAUSED", "COMPLETED, ACTIVE"})
    void updateProject_differentStatus_isRejectedAndNothingSaved(ProjectStatus from, ProjectStatus to) {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setStatus(from);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setStatus(to);

        assertErrorCode(() -> projectService.updateProject(PROJECT_ID, req), ErrorCode.STATUS_NOT_CHANGEABLE);

        assertThat(project.getStatus()).isEqualTo(from);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "ACTIVE, NULL", "ACTIVE, ACTIVE", "COMPLETED, COMPLETED"
    })
    void updateProject_statusAbsentOrUnchanged_isAcceptedAndPublishesNothing(ProjectStatus from, ProjectStatus to) {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setStatus(from);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setStatus(to);

        projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getStatus()).isEqualTo(from);
        verify(projectRepository).save(project);
        verifyNoInteractions(eventPublisher);
    }

    // -------------------------------------------------------------------------
    // admin-only completion and projectBalance of the detail (US-122, US-123)
    // -------------------------------------------------------------------------

    @Test
    void getProjectById_admin_returnsCompletionAndProjectBalance() {
        Project project = buildPricedProject(ProjectStep.HANDOVER);
        stubDetail(project);
        authenticateWith("ROLE_ADMIN");
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(PROJECT_ID)).thenReturn(List.of(Invoice.builder()
                .project(project).kind(InvoiceKind.DEPOSIT).status(InvoiceStatus.PAID)
                .amount(new BigDecimal("900")).build()));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getProjectBalance().amount()).isEqualByComparingTo("2100");
        assertThat(result.getProjectBalance().issued()).isFalse();
        assertThat(result.getCompletion().ready()).isFalse();
        assertThat(result.getCompletion().blocker()).isEqualTo(ProjectCompletionBlocker.BALANCE_NOT_ISSUED);
    }

    @Test
    void getProjectById_adminNothingLeftToDo_completionIsReady() {
        Project project = buildProjectAt(ProjectStep.HANDOVER);
        stubDetail(project);
        authenticateWith("ROLE_ADMIN");
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(PROJECT_ID)).thenReturn(List.of());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getCompletion().ready()).isTrue();
        assertThat(result.getCompletion().blocker()).isNull();
        assertThat(result.getProjectBalance().amount()).isNull();
    }

    @Test
    void getProjectById_customer_getsNoAdminFieldsAndNoInvoiceQuery() {
        Project project = buildPricedProject(ProjectStep.HANDOVER);
        stubDetail(project);
        authenticateWith("ROLE_CUSTOMER");

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getCompletion()).isNull();
        assertThat(result.getProjectBalance()).isNull();
        verify(invoiceRepository, never()).findByProjectIdAndChangeRequestIsNull(any());
    }

    // -------------------------------------------------------------------------
    // identity verification record (US-116): admins only
    // -------------------------------------------------------------------------

    @Test
    void getProjectById_admin_returnsTheIdentityVerificationRecord() {
        Project project = verifiedProject();
        stubDetail(project);
        authenticateWith("ROLE_ADMIN");

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getIdentityVerification().method()).isEqualTo(IdentityVerificationMethod.VIDEO_CALL);
        assertThat(result.getIdentityVerification().note()).isEqualTo("SECRET-NOTE");
        assertThat(result.getIdentityVerification().verifiedByName()).isEqualTo("Admin An");
        assertThat(result.getIdentityVerification().verifiedAt())
                .isEqualTo(java.time.Instant.parse("2026-12-01T08:00:00Z"));
    }

    @Test
    void getProjectById_owner_neverReceivesTheVerificationNote() {
        Project project = verifiedProject();
        stubDetail(project);
        authenticateWith("ROLE_CUSTOMER");

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getIdentityVerification()).isNull();
        // the owner still learns that signing is possible
        assertThat(result.getIdentityVerifiedAt()).isEqualTo(java.time.Instant.parse("2026-12-01T08:00:00Z"));
        assertThat(tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(result))
                .doesNotContain("SECRET-NOTE", "VIDEO_CALL", "Admin An");
    }

    @Test
    void getProjectById_adminLegacyVerificationWithoutRecord_hasNullMethodNoteAndName() {
        Project project = buildProjectAt(ProjectStep.BUILD);
        project.setIdentityVerifiedAt(java.time.LocalDateTime.of(2026, 12, 1, 8, 0));
        stubDetail(project);
        authenticateWith("ROLE_ADMIN");

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getIdentityVerification().method()).isNull();
        assertThat(result.getIdentityVerification().note()).isNull();
        assertThat(result.getIdentityVerification().verifiedByName()).isNull();
    }

    @Test
    void getProjectById_adminNotVerified_hasNoRecord() {
        stubDetail(buildProjectAt(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION));
        authenticateWith("ROLE_ADMIN");

        assertThat(projectService.getProjectById(PROJECT_ID).getIdentityVerification()).isNull();
    }

    @Test
    void getProjectById_returnsTheContractRevision() {
        stubDetail(buildProjectAt(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION));
        authenticateWith("ROLE_ADMIN");
        com.orivo.OS.entity.Contract contract = com.orivo.OS.entity.Contract.builder().contractNumber("FP-1").build();
        contract.setRevision(3);
        when(contractRepository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(contract));

        assertThat(projectService.getProjectById(PROJECT_ID).getContract().getRevision()).isEqualTo(3);
    }

    private Project verifiedProject() {
        Project project = buildProjectAt(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        User admin = User.builder().email("admin@example.com").fullName("Admin An").build();
        project.setIdentityVerifiedAt(java.time.LocalDateTime.of(2026, 12, 1, 8, 0));
        project.setIdentityVerifiedBy(admin);
        project.setIdentityVerificationMethod(IdentityVerificationMethod.VIDEO_CALL);
        project.setIdentityVerificationNote("SECRET-NOTE");
        return project;
    }

    private void stubDetail(Project project) {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(List.of());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project)).thenReturn(List.of());
    }

    private void authenticateWith(String authority) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, null,
                List.of(new SimpleGrantedAuthority(authority))));
        SecurityContextHolder.setContext(context);
    }

    @Test
    void updateProject_rejectedWithStatusChange_publishesNothing() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setStatus(ProjectStatus.CANCELLED);
        req.setBudgetCurrency("USD");

        assertErrorCode(() -> projectService.updateProject(PROJECT_ID, req), ErrorCode.CURRENCY_NOT_CHANGEABLE);

        verifyNoInteractions(eventPublisher);
    }

    private List<NotificationEvent> notifications() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
                .filter(NotificationEvent.class::isInstance).map(NotificationEvent.class::cast).toList();
    }

    private NotificationEvent ofType(List<NotificationEvent> events, NotificationType type) {
        return events.stream().filter(e -> e.types().contains(type)).findFirst().orElseThrow();
    }

    private NotificationEvent onlyNotification(NotificationType type) {
        List<NotificationEvent> events = notifications();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).types()).containsExactly(type);
        return events.get(0);
    }

    // -------------------------------------------------------------------------
    // pause (US-124)
    // -------------------------------------------------------------------------

    @Test
    void getProjectById_mapsStatusInfoFromTheLatestChangeToTheCurrentStatus() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setStatus(ProjectStatus.PAUSED);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectStatusChangeRepository.findFirstByProjectIdAndToStatusOrderByChangedAtDesc(PROJECT_ID,
                ProjectStatus.PAUSED)).thenReturn(Optional.of(ProjectStatusChange.builder().reason("On hold")
                .changedBy(UUID.randomUUID()).changedAt(LocalDateTime.of(2026, 12, 12, 8, 0)).build()));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getStatusInfo().reason()).isEqualTo("On hold");
        assertThat(result.getStatusInfo().changedAt()).isEqualTo(Instant.parse("2026-12-12T08:00:00Z"));
    }

    @Test
    void getProjectById_noRecordedChange_hasNoStatusInfo() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(projectService.getProjectById(PROJECT_ID).getStatusInfo()).isNull();
    }

    @Test
    void assignLead_pausedProject_isStillAllowed() {
        User lead = User.builder().id(LEAD_ID).fullName("Lead Person").role(Role.ADMIN)
                .status(UserStatus.ACTIVE).build();
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        project.setStatus(ProjectStatus.PAUSED);
        stubAdvance(project);
        when(userRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(LEAD_ID);

        projectService.assignLead(PROJECT_ID, req);

        assertThat(project.getLead()).isSameAs(lead);
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.PAUSED);
    }

    // -------------------------------------------------------------------------
    // customer country (US-127)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "GLOBAL,  NULL, USD",
            "GLOBAL,  VND,  VND",
            "VIETNAM, NULL, VND",
            "VIETNAM, USD,  USD"})
    void createProject_currencyDefaultsFromCountry_sentCurrencyWins(CustomerCountry country, String requested,
                                                                   BudgetCurrency expected) {
        customer.setCountry(country);
        CreateProjectRequest req = buildCreateRequest();
        req.setBudgetCurrency(requested);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectSummaryResponse result = projectService.createProject(req, null);

        assertThat(result.getCurrency()).isEqualTo(expected);
        assertThat(result.getCountry()).isEqualTo(country);
    }

    @Test
    void getProjectById_returnsTheProjectsCountry_notTheOwnersCurrentOne() {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        project.setCountry(CustomerCountry.GLOBAL);
        customer.setCountry(CustomerCountry.VIETNAM);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(projectService.getProjectById(PROJECT_ID).getCountry()).isEqualTo(CustomerCountry.GLOBAL);
    }

    // -------------------------------------------------------------------------
    // continuous development (US-137)
    // -------------------------------------------------------------------------

    @Test
    void createProject_continuous_isStoredAndReturnedInSummary() {
        CreateProjectRequest req = buildCreateRequest();
        req.setContractType(ProjectContractType.CONTINUOUS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectSummaryResponse result = projectService.createProject(req, null);

        assertThat(result.getContractType()).isEqualTo(ProjectContractType.CONTINUOUS);
        verify(projectRepository, atLeastOnce())
                .save(argThat(p -> p.getContractType() == ProjectContractType.CONTINUOUS));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = {"TIME_MATERIAL", "RETAINER"})
    void createProject_unavailableContractType_savesNothing(ProjectContractType type) {
        CreateProjectRequest req = buildCreateRequest();
        req.setContractType(type);

        assertErrorCode(() -> projectService.createProject(req, null), ErrorCode.INVALID_CONTRACT_TYPE);

        verifyNoInteractions(projectRepository, storageService);
    }

    @Test
    void updateProject_changeModelAtRequirementAnalysis_isApplied() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setContractType(ProjectContractType.CONTINUOUS);

        projectService.updateProject(PROJECT_ID, req);

        assertThat(project.getContractType()).isEqualTo(ProjectContractType.CONTINUOUS);
    }

    @Test
    void updateProject_changeModelAfterRequirementAnalysis_savesNothing() {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setContractType(ProjectContractType.CONTINUOUS);

        assertErrorCode(() -> projectService.updateProject(PROJECT_ID, req),
                ErrorCode.CONTRACT_TYPE_NOT_CHANGEABLE);

        assertThat(project.getContractType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        verify(projectRepository, never()).save(any(Project.class));
    }

    @Test
    void setPrice_continuousProject_isWrongContractModel() {
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_ESTIMATING, null);

        assertSetPriceRejected(project, ErrorCode.WRONG_CONTRACT_MODEL);
    }

    @Test
    void submitPriceDecision_continuousConfirm_issuesNoDepositAndNotifiesAdminsOfTheRate() {
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "52000.00");
        stubPriceDecision(project);
        PriceConfirmationRequest req = buildDecision(PriceDecision.CONFIRMED);
        req.setPointRate(new BigDecimal("52000"));

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID, req);

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(result.getPointRate()).isEqualByComparingTo("52000");
        assertThat(result.getPrice()).isNull();
        assertThat(result.getDevelopmentDays()).isNull();
        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator);
        verify(eventPublisher).publishEvent(new ContractGenerationRequestedEvent(PROJECT_ID));
        assertThat(onlyNotification(NotificationType.ADMIN_POINT_RATE_CONFIRMED).actorUserId())
                .isEqualTo(customer.getId());
        verify(projectActivityService).record(eq(project), eq(customer),
                eq("Confirmed the rate of VND 52,000 per story point"));
    }

    @Test
    void submitPriceDecision_continuousConfirmStaleRate_isRejectedWithCurrentRate() {
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "52000.00");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        PriceConfirmationRequest req = buildDecision(PriceDecision.CONFIRMED);
        req.setPointRate(new BigDecimal("50000"));

        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID, req))
                .isInstanceOfSatisfying(PointRateChangedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.POINT_RATE_CHANGED);
                    assertThat(e.getCurrent().pointRate()).isEqualByComparingTo("52000");
                    assertThat(e.getCurrent().currency()).isEqualTo(BudgetCurrency.VND);
                });

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(eventPublisher, projectActivityService, invoiceRepository);
    }

    @Test
    void submitPriceDecision_continuousConfirmWithoutRate_isAFieldError() {
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "52000.00");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID,
                buildDecision(PriceDecision.CONFIRMED))).isInstanceOf(FieldValidationException.class);

        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void submitPriceDecision_continuousReEstimate_needsNoRate() {
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "52000.00");
        stubPriceDecision(project);

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID,
                buildDecision(PriceDecision.RE_ESTIMATE));

        assertThat(result.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        onlyNotification(NotificationType.ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED);
        verify(invoiceRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({"VND, 52000", "USD, 2"})
    void getProjectById_adminSeesDefaultRateInProjectCurrency(BudgetCurrency currency, String expected) {
        authenticateWith("ROLE_ADMIN");
        Project project = buildContinuousProject(ProjectStep.CONFIRM_PRICE_ESTIMATING, null);
        project.setBudgetCurrency(currency);
        stubDetail(project);

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getDefaultPointRate()).isEqualByComparingTo(expected);
        assertThat(result.getPointRate()).isNull();
    }

    @Test
    void getProjectById_noDefaultRateOnceSentOrForFixedPriceOrCustomer() {
        authenticateWith("ROLE_ADMIN");
        Project sent = buildContinuousProject(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "52000");
        stubDetail(sent);
        assertThat(projectService.getProjectById(PROJECT_ID).getDefaultPointRate()).isNull();

        stubDetail(buildProject(PROJECT_ID, ProjectStage.CONFIRM));
        assertThat(projectService.getProjectById(PROJECT_ID).getDefaultPointRate()).isNull();

        authenticateWith("ROLE_CUSTOMER");
        stubDetail(buildContinuousProject(ProjectStep.CONFIRM_PRICE_ESTIMATING, null));
        assertThat(projectService.getProjectById(PROJECT_ID).getDefaultPointRate()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"ROLE_ADMIN", "ROLE_CUSTOMER"})
    void getProjectById_continuousProject_showsBillingToBothSides(String authority) {
        authenticateWith(authority);
        Project project = buildContinuousProject(ProjectStep.BUILD, "52000.00");
        stubDetail(project);
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(PROJECT_ID)).thenReturn(List.of(
                Invoice.builder().kind(InvoiceKind.PERIOD).status(InvoiceStatus.PENDING).storyPoints(5)
                        .amount(new BigDecimal("260000.00")).build()));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getBilling().invoiceCount()).isEqualTo(1);
        assertThat(result.getBilling().pointsBilled()).isEqualTo(5);
        assertThat(result.getBilling().outstandingAmount()).isEqualByComparingTo("260000");
        if (authority.equals("ROLE_CUSTOMER")) {
            assertThat(result.getCompletion()).isNull();
            assertThat(result.getProjectBalance()).isNull();
        }
    }

    @Test
    void getProjectById_fixedPriceProject_hasNoBilling() {
        authenticateWith("ROLE_CUSTOMER");
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubDetail(project);

        assertThat(projectService.getProjectById(PROJECT_ID).getBilling()).isNull();
        verifyNoInteractions(invoiceRepository);
    }

    private Project buildContinuousProject(ProjectStep step, String rate) {
        Project project = buildProject(PROJECT_ID, ProjectStage.CONFIRM);
        project.setContractType(ProjectContractType.CONTINUOUS);
        project.setStep(step);
        project.setPointRate(rate == null ? null : new BigDecimal(rate));
        return project;
    }

    // ---- continuous projects in lists and detail (US-141)

    private Project continuousAt(UUID id) {
        Project project = buildProject(id, ProjectStage.BUILD);
        project.setContractType(ProjectContractType.CONTINUOUS);
        project.setPointRate(new BigDecimal("2"));
        return project;
    }

    private static PeriodInvoiceTotals totals(UUID projectId, String billed, String paid) {
        return new PeriodInvoiceTotals(projectId, 1L, 5L, new BigDecimal(billed), new BigDecimal(paid));
    }

    @Test
    void getAllProjects_mixedModels_usesOneGroupedQueryForTheContinuousOnesOnly() {
        UUID fixedId = UUID.randomUUID();
        Project fixedPrice = buildProject(fixedId, ProjectStage.BUILD);
        fixedPrice.setPrice(new BigDecimal("3000"));
        Project billed = continuousAt(PROJECT_ID);
        Project notBilled = continuousAt(PROJECT_ID_2);
        when(projectRepository.findAll()).thenReturn(List.of(billed, fixedPrice, notBilled));
        when(invoiceRepository.sumPeriodInvoicesByProject(List.of(PROJECT_ID, PROJECT_ID_2)))
                .thenReturn(List.of(totals(PROJECT_ID, "10", "4")));

        List<ProjectSummaryResponse> result = projectService.getAllProjects();

        assertThat(result).extracting(ProjectSummaryResponse::getId)
                .containsExactly(PROJECT_ID, fixedId, PROJECT_ID_2);
        assertThat(result.get(0).getPrice()).isNull();
        assertThat(result.get(0).getPointRate()).isEqualByComparingTo("2");
        assertThat(result.get(0).getBilling().billedAmount()).isEqualByComparingTo("10");
        assertThat(result.get(0).getBilling().outstandingAmount()).isEqualByComparingTo("6");
        assertThat(result.get(0).getFlag()).isEqualTo(ProjectFlag.UNPAID);
        assertThat(result.get(1).getBilling()).isNull();
        assertThat(result.get(1).getPointRate()).isNull();
        assertThat(result.get(1).getPrice()).isEqualByComparingTo("3000");
        assertThat(result.get(1).getFlag()).isEqualTo(ProjectFlag.UNPAID);
        assertThat(result.get(2).getBilling().invoiceCount()).isZero();
        assertThat(result.get(2).getFlag()).isNull();
        verify(invoiceRepository).sumPeriodInvoicesByProject(any());
        verifyNoMoreInteractions(invoiceRepository);
    }

    @Test
    void getMyProjects_continuousProject_carriesBilling() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(continuousAt(PROJECT_ID)));
        when(invoiceRepository.sumPeriodInvoicesByProject(List.of(PROJECT_ID)))
                .thenReturn(List.of(totals(PROJECT_ID, "10", "10")));

        ProjectSummaryResponse summary = projectService.getMyProjects().get(0);

        assertThat(summary.getBilling().paidAmount()).isEqualByComparingTo("10");
        assertThat(summary.getFlag()).isNull();
    }

    @Test
    void getAllProjects_allFixedPrice_runsNoPeriodQuery() {
        Project untyped = buildProject(PROJECT_ID_2, ProjectStage.BUILD);
        untyped.setContractType(null);
        when(projectRepository.findAll())
                .thenReturn(List.of(buildProject(PROJECT_ID, ProjectStage.BUILD), untyped));

        assertThat(projectService.getAllProjects())
                .allSatisfy(summary -> assertThat(summary.getBilling()).isNull());

        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void resolveFlag_continuousOverdueWinsOverUnpaid() {
        Project project = continuousAt(PROJECT_ID);
        project.setDueDate(TODAY.minusDays(1));
        when(invoiceRepository.sumPeriodInvoicesByProject(List.of(PROJECT_ID)))
                .thenReturn(List.of(totals(PROJECT_ID, "10", "0")));

        assertThat(flagOf(project)).isEqualTo(ProjectFlag.OVERDUE);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void resolveFlag_continuousNotActive_hasNoFlag(ProjectStatus status) {
        Project project = continuousAt(PROJECT_ID);
        project.setStatus(status);
        when(invoiceRepository.sumPeriodInvoicesByProject(List.of(PROJECT_ID)))
                .thenReturn(List.of(totals(PROJECT_ID, "10", "0")));

        assertThat(flagOf(project)).isNull();
    }

    @Test
    void getProjectById_adminContinuousProject_hasCompletionAndBillingButNoBalance() {
        Project project = continuousAt(PROJECT_ID);
        stubDetail(project);
        authenticateWith("ROLE_ADMIN");
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(PROJECT_ID)).thenReturn(List.of(Invoice.builder()
                .project(project).kind(InvoiceKind.PERIOD).status(InvoiceStatus.PENDING).storyPoints(5)
                .amount(new BigDecimal("10")).build()));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getPrice()).isNull();
        assertThat(result.getProjectBalance()).isNull();
        assertThat(result.getBilling().outstandingAmount()).isEqualByComparingTo("10");
        assertThat(result.getFlag()).isEqualTo(ProjectFlag.UNPAID);
        assertThat(result.getCompletion().blocker()).isEqualTo(ProjectCompletionBlocker.INVOICES_NOT_PAID);
    }
}

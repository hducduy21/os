package com.fis.OS.service;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.request.PriceConfirmationRequest;
import com.fis.OS.dto.request.SetPriceRequest;
import com.fis.OS.dto.request.UpdateProjectRequest;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.ChatService;
import com.fis.OS.service.impl.ProjectServiceImpl;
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
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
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
    private InvoiceRepository invoiceRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ChatService chatService;

    @InjectMocks
    private ProjectServiceImpl projectService;

    private static final String EMAIL = "customer@example.com";
    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID PROJECT_ID_2 = UUID.randomUUID();
    private static final UUID UNKNOWN_ID = UUID.randomUUID();
    private static final UUID LEAD_ID = UUID.randomUUID();
    private User customer;

    @BeforeEach
    void setUp() {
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
        Project project = buildProject(PROJECT_ID, ProjectStage.SIGN_OFF);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.getId()).isEqualTo(PROJECT_ID);
        assertThat(result.getStage()).isEqualTo(ProjectStage.SIGN_OFF);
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
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.createProject(req, null);

        assertThat(result.getBudget()).isEqualByComparingTo("2000");
    }

    @Test
    void createProject_savesProjectTwice_firstForId_secondForCode() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID_2, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.createProject(req, null);

        verify(projectRepository, times(2)).save(any(Project.class));
    }

    @Test
    void createProject_doesNotCreateInvoice() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.createProject(req, null);

        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void createProject_logsInitialActivity() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.createProject(req, null);

        verify(projectActivityRepository).save(argThat(a -> "Project created".equals(a.getAction())));
    }

    // -------------------------------------------------------------------------
    // advanceStage
    // -------------------------------------------------------------------------

    @Test
    void advanceStage_fromRequirements_advancesToSignOff() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.advanceStage(PROJECT_ID);

        assertThat(result.getStage()).isEqualTo(ProjectStage.SIGN_OFF);
    }

    @Test
    void advanceStage_fromSignOff_advancesToBuild() {
        Project project = buildProject(PROJECT_ID, ProjectStage.SIGN_OFF);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.advanceStage(PROJECT_ID);

        assertThat(result.getStage()).isEqualTo(ProjectStage.BUILD);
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
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        projectService.advanceStage(PROJECT_ID);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Stage advanced to SIGN_OFF")));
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
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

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
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        projectService.assignLead(PROJECT_ID, req);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Lead assigned: Lead Person")));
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

    // -------------------------------------------------------------------------
    // setPrice
    // -------------------------------------------------------------------------

    @Test
    void setPrice_setsPriceWaitingConfirmation_withoutCreatingInvoice() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("3000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo("3000");
        assertThat(project.getPriceConfirmationStatus()).isEqualTo(PriceConfirmationStatus.WAITING_CONFIRMATION);
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void setPrice_afterReEstimateRequest_revisesPriceAndWaitsForConfirmationAgain() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setPrice(new BigDecimal("3000"));
        project.setPriceConfirmationStatus(PriceConfirmationStatus.RE_ESTIMATE);
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("2500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        assertThat(project.getPrice()).isEqualByComparingTo("2500");
        assertThat(project.getPriceConfirmationStatus()).isEqualTo(PriceConfirmationStatus.WAITING_CONFIRMATION);
        verify(projectActivityRepository).save(argThat(a -> a.getAction().startsWith("Revised the project cost estimate")));
    }

    @Test
    void setPrice_alreadyConfirmed_throwsPriceAlreadyConfirmed() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setPrice(new BigDecimal("3000"));
        project.setPriceConfirmationStatus(PriceConfirmationStatus.CONFIRMED);
        SetPriceRequest req = new SetPriceRequest();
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
    void setPrice_projectNotFound_throwsProjectNotFound() {
        SetPriceRequest req = new SetPriceRequest();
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
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("1500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.setPrice(PROJECT_ID, req);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().startsWith("Estimated the project cost at")));
    }

    // -------------------------------------------------------------------------
    // submitPriceDecision
    // -------------------------------------------------------------------------

    @Test
    void submitPriceDecision_confirm_setsConfirmAndCreatesDepositInvoice() {
        Project project = buildPricedProject(PriceConfirmationStatus.WAITING_CONFIRMATION);
        stubPriceDecision(project);
        when(invoiceRepository.count()).thenReturn(0L);

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceConfirmationStatus.CONFIRMED));

        assertThat(result.getPriceConfirmationStatus()).isEqualTo(PriceConfirmationStatus.CONFIRMED);
        verify(invoiceRepository).save(argThat(inv ->
                inv.getKind() == InvoiceKind.DEPOSIT
                && inv.getAmount().compareTo(new BigDecimal("1500")) == 0));
    }

    @Test
    void submitPriceDecision_reEstimate_setsReEstimateWithoutInvoice() {
        Project project = buildPricedProject(PriceConfirmationStatus.WAITING_CONFIRMATION);
        stubPriceDecision(project);

        ProjectDetailResponse result = projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceConfirmationStatus.RE_ESTIMATE));

        assertThat(result.getPriceConfirmationStatus()).isEqualTo(PriceConfirmationStatus.RE_ESTIMATE);
        verify(invoiceRepository, never()).save(any(Invoice.class));
        verify(projectActivityRepository).save(argThat(a -> a.getAction().startsWith("Requested a re-estimate")));
    }

    @Test
    void submitPriceDecision_stillEstimating_throwsPriceNotAwaitingConfirmation() {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceConfirmationStatus.CONFIRMED)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);
    }

    @Test
    void submitPriceDecision_statusNotConfirmOrReEstimate_throwsInvalidStatus() {
        assertThatThrownBy(() -> projectService.submitPriceDecision(PROJECT_ID, buildDecision(PriceConfirmationStatus.WAITING_CONFIRMATION)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
    }

    // -------------------------------------------------------------------------
    // updateProject
    // -------------------------------------------------------------------------

    @Test
    void updateProject_appliesOnlyNonNullFields() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setName("Renamed");
        req.setFeatures(Set.of(ProjectFeature.BLOG));
        req.setNda(true);
        req.setDueDate(LocalDate.of(2026, 12, 31));

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, req);

        assertThat(result.getName()).isEqualTo("Renamed");
        assertThat(project.getFeatures()).containsExactly(ProjectFeature.BLOG);
        assertThat(project.getNda()).isTrue();
        assertThat(project.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(project.getEntityName()).isEqualTo("Test Company");
        assertThat(project.getBudget()).isEqualByComparingTo("2000");
        assertThat(project.getStage()).isEqualTo(ProjectStage.BUILD);
        verify(projectActivityRepository).save(argThat(a -> a.getAction().equals("Project details updated")));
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
    void updateProjectLinks_projectWithoutLinks_setsProvidedKeys() {
        Project project = buildProject(PROJECT_ID, ProjectStage.BUILD);
        stubPriceDecision(project);
        ProjectLinks req = ProjectLinks.builder().designLink("https://figma.com/new").build();

        ProjectDetailResponse result = projectService.updateProjectLinks(PROJECT_ID, req);

        assertThat(project.getLinks().getDesignLink()).isEqualTo("https://figma.com/new");
        assertThat(result.getLinks().getRepoLink()).isNull();
        verify(projectActivityRepository).save(argThat(a -> a.getAction().equals("Project links updated")));
    }

    @Test
    void updateProject_unsupportedContractType_throwsInvalidContractType() {
        UpdateProjectRequest req = new UpdateProjectRequest();
        req.setContractType(ProjectContractType.values()[ProjectContractType.values().length - 1]);
        assumeTrue(req.getContractType() != ProjectContractType.FIXED_PRICE);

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
    // Helpers
    // -------------------------------------------------------------------------

    private Project buildPricedProject(PriceConfirmationStatus status) {
        Project project = buildProject(PROJECT_ID, ProjectStage.REQUIREMENTS);
        project.setPrice(new BigDecimal("3000"));
        project.setPriceConfirmationStatus(status);
        return project;
    }

    private void stubPriceDecision(Project project) {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectReferenceRepository.findByProject(project)).thenReturn(List.of());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project)).thenReturn(List.of());
    }

    private PriceConfirmationRequest buildDecision(PriceConfirmationStatus status) {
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
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .entityType(EntityType.small)
                .entityName("Test Company")
                .entityPhone("+84901234567")
                .timeline(ProjectTimeline.FIS_ESTIMATE)
                .contractType(ProjectContractType.FIXED_PRICE)
                .stage(stage)
                .status(ProjectStatus.ACTIVE)
                .budget(new BigDecimal("2000"))
                .budgetCurrency(BudgetCurrency.VND)
                .nda(false)
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .features(Set.of())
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
        req.setTimeline(ProjectTimeline.FIS_ESTIMATE);
        req.setFeatures(Set.of(ProjectFeature.CONTACT));
        req.setBudget(new BigDecimal("2000"));
        req.setContractType(ProjectContractType.FIXED_PRICE);
        return req;
    }
}

package com.fis.OS.service;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.request.SetPriceRequest;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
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
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
    private InvoiceRepository invoiceRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProjectServiceImpl projectService;

    private static final String EMAIL = "customer@example.com";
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
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(project));

        List<ProjectSummaryResponse> result = projectService.getMyProjects();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo(1L);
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
        Project project = buildProject(1L, ProjectStage.SIGN_OFF);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(1L);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getStage()).isEqualTo(ProjectStage.SIGN_OFF);
    }

    @Test
    void getProjectById_adminAccess_returnsDetail() {
        User admin = buildAdmin();
        Project project = buildProject(1L, ProjectStage.BUILD);
        project.setCustomer(buildCustomer()); // different customer
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectReferenceRepository.findByProject(project)).thenReturn(Collections.emptyList());
        when(projectActivityRepository.findByProjectOrderByCreatedAtDesc(project))
                .thenReturn(Collections.emptyList());

        ProjectDetailResponse result = projectService.getProjectById(1L);

        assertThat(result.getId()).isEqualTo(1L);
    }

    @Test
    void getProjectById_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.getProjectById(99L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void getProjectById_anotherCustomer_throwsForbiddenAccess() {
        User other = User.builder().id(99L).email("other@example.com")
                .role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        project.setCustomer(other); // belongs to different customer

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.getProjectById(1L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN_ACCESS);
    }

    // -------------------------------------------------------------------------
    // createProject
    // -------------------------------------------------------------------------

    @Test
    void createProject_storesBudget() {
        CreateProjectRequest req = buildCreateRequest();
        req.setBudget(new BigDecimal("2000"));
        Project saved = buildProject(1L, ProjectStage.REQUIREMENTS);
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
        Project saved = buildProject(5L, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.createProject(req, null);

        verify(projectRepository, times(2)).save(any(Project.class));
    }

    @Test
    void createProject_doesNotCreateInvoice() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(1L, ProjectStage.REQUIREMENTS);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.save(any(Project.class))).thenReturn(saved);
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.createProject(req, null);

        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void createProject_logsInitialActivity() {
        CreateProjectRequest req = buildCreateRequest();
        Project saved = buildProject(1L, ProjectStage.REQUIREMENTS);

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
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.advanceStage(1L);

        assertThat(result.getStage()).isEqualTo(ProjectStage.SIGN_OFF);
    }

    @Test
    void advanceStage_fromSignOff_advancesToBuild() {
        Project project = buildProject(1L, ProjectStage.SIGN_OFF);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.advanceStage(1L);

        assertThat(result.getStage()).isEqualTo(ProjectStage.BUILD);
    }

    @Test
    void advanceStage_atFinalStage_throwsInvalidStageTransition() {
        Project project = buildProject(1L, ProjectStage.HANDOVER);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.advanceStage(1L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_STAGE_TRANSITION);
    }

    @Test
    void advanceStage_projectNotFound_throwsProjectNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.advanceStage(999L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void advanceStage_logsActivity() {
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        projectService.advanceStage(1L);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Stage advanced to DESIGN")));
    }

    // -------------------------------------------------------------------------
    // assignLead
    // -------------------------------------------------------------------------

    @Test
    void assignLead_validLead_assignsAndReturns() {
        User lead = User.builder().id(10L).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(10L);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(userRepository.findById(10L)).thenReturn(Optional.of(lead));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.assignLead(1L, req);

        assertThat(project.getLead()).isEqualTo(lead);
        assertThat(result.getLeadName()).isEqualTo("Lead Person");
    }

    @Test
    void assignLead_leadNotFound_throwsUserNotFound() {
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(99L);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.assignLead(1L, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    @Test
    void assignLead_projectNotFound_throwsProjectNotFound() {
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(10L);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.assignLead(999L, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void assignLead_logsActivity() {
        User lead = User.builder().id(10L).email("lead@example.com")
                .fullName("Lead Person").role(Role.ADMIN).status(UserStatus.ACTIVE).build();
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        AssignLeadRequest req = new AssignLeadRequest();
        req.setLeadId(10L);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(userRepository.findById(10L)).thenReturn(Optional.of(lead));
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        projectService.assignLead(1L, req);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Lead assigned: Lead Person")));
    }

    // -------------------------------------------------------------------------
    // getAllProjects
    // -------------------------------------------------------------------------

    @Test
    void getAllProjects_returnsAllProjects() {
        Project p1 = buildProject(1L, ProjectStage.REQUIREMENTS);
        Project p2 = buildProject(2L, ProjectStage.BUILD);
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
    // Helpers
    // -------------------------------------------------------------------------

    private User buildCustomer() {
        return User.builder()
                .id(1L)
                .email(EMAIL)
                .password("encoded")
                .fullName("Customer Name")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private User buildAdmin() {
        return User.builder()
                .id(2L)
                .email("admin@example.com")
                .password("encoded")
                .fullName("Admin Name")
                .role(Role.ADMIN)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject(Long id, ProjectStage stage) {
        return Project.builder()
                .id(id)
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .entityType(EntityType.small)
                .entityName("Test Company")
                .entityPhone("+84901234567")
                .timeline(ProjectTimeline.FLEX)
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
        req.setTimeline(ProjectTimeline.FLEX);
        req.setFeatures(Set.of(ProjectFeature.CONTACT));
        req.setBudget(new BigDecimal("2000"));
        req.setContractType(ProjectContractType.FIXED_PRICE);
        return req;
    }

    // -------------------------------------------------------------------------
    // setPrice
    // -------------------------------------------------------------------------

    @Test
    void setPrice_setsProjectPriceAndCreatesDepositInvoice() {
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("3000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(invoiceRepository.count()).thenReturn(0L);
        when(invoiceRepository.save(any(Invoice.class))).thenReturn(new Invoice());
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        ProjectSummaryResponse result = projectService.setPrice(1L, req);

        verify(invoiceRepository).save(argThat(inv ->
                inv.getKind() == InvoiceKind.DEPOSIT
                && inv.getAmount().compareTo(new BigDecimal("1500")) == 0));
    }

    @Test
    void setPrice_projectNotFound_throwsProjectNotFound() {
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("1000"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.setPrice(99L, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void setPrice_logsActivity() {
        Project project = buildProject(1L, ProjectStage.REQUIREMENTS);
        SetPriceRequest req = new SetPriceRequest();
        req.setPrice(new BigDecimal("1500"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(projectRepository.findById(1L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);
        when(invoiceRepository.count()).thenReturn(0L);
        when(invoiceRepository.save(any(Invoice.class))).thenReturn(new Invoice());
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenReturn(new ProjectActivity());

        projectService.setPrice(1L, req);

        verify(projectActivityRepository).save(argThat(a ->
                a.getAction().contains("Price set to")));
    }
}

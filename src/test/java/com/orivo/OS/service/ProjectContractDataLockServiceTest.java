package com.orivo.OS.service;

import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.impl.ProjectServiceImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for the contract data lock of {@link ProjectServiceImpl#updateProject} (US-40).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectContractDataLockServiceTest {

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
    private ProjectStateMachine projectStateMachine;

    @Mock
    private ProjectStatusChangeRepository projectStatusChangeRepository;
    @Mock
    private Clock clock;

    @InjectMocks
    private ProjectServiceImpl projectService;

    private static final String EMAIL = "admin@example.com";
    private static final UUID PROJECT_ID = UUID.randomUUID();

    /** Every contract field of the admin PATCH, with a request that re-sends the stored value and one that differs. */
    enum Field {
        ENTITY_TYPE(r -> r.setEntityType(EntityType.small),
                r -> r.setEntityType(otherThan(EntityType.small))),
        ENTITY_NAME(r -> r.setEntityName("Company"), r -> r.setEntityName("Other")),
        ENTITY_PHONE(r -> r.setEntityPhone("0901"), r -> r.setEntityPhone("0902")),
        ENTITY_EMAIL(r -> r.setEntityEmail("a@b.vn"), r -> r.setEntityEmail("c@d.vn")),
        ENTITY_ADDRESS(r -> r.setEntityAddress("Street 1"), r -> r.setEntityAddress("Street 2")),
        ENTITY_TAX_ID(r -> r.setEntityTaxId("031"), r -> r.setEntityTaxId("032")),
        ENTITY_TIMEZONE(r -> r.setEntityTimezone("Asia/Ho_Chi_Minh"), r -> r.setEntityTimezone("UTC")),
        ENTITY_USER_POSITION(r -> r.setEntityUserPosition(" Director "), r -> r.setEntityUserPosition("CEO")),
        ENTITY_USER_POSITION_CLEAR(r -> r.setEntityUserPosition("Director"), r -> r.setEntityUserPosition(" ")),
        NAME(r -> r.setName("Name"), r -> r.setName("Renamed")),
        TYPE(r -> r.setType(ProjectType.WEBSITE), r -> r.setType(otherThan(ProjectType.WEBSITE))),
        DESCRIPTION(r -> r.setDescription("Desc"), r -> r.setDescription("New desc")),
        CURRENT_WEBSITE_URL(r -> r.setCurrentWebsiteUrl("https://old.vn"),
                r -> r.setCurrentWebsiteUrl("https://new.vn")),
        STYLE_DESCRIPTION(r -> r.setStyleDescription("Minimal"), r -> r.setStyleDescription("Bold")),
        EXPECTED_USERS(r -> r.setExpectedUsers("100"), r -> r.setExpectedUsers("200")),
        NDA(r -> r.setNda(false), r -> r.setNda(true)),
        FEATURES(r -> r.setFeatures(List.of(" Blog ", "", "Blog")), r -> r.setFeatures(List.of("Shop"))),
        FEATURE_SPECS(r -> r.setFeatureSpecs(List.of(new FeatureSpec(" F ", "d", "a"))),
                r -> r.setFeatureSpecs(List.of(new FeatureSpec("F", "changed", "a")))),
        NON_FUNCTIONAL(r -> r.setNonFunctional(List.of(new NonFunctionalRequirement(" N ", "r", "t"))),
                r -> r.setNonFunctional(List.of()));

        private final Consumer<UpdateProjectRequest> same;
        private final Consumer<UpdateProjectRequest> changed;

        Field(Consumer<UpdateProjectRequest> same, Consumer<UpdateProjectRequest> changed) {
            this.same = same;
            this.changed = changed;
        }

        private static <E extends Enum<E>> E otherThan(E value) {
            for (E candidate : value.getDeclaringClass().getEnumConstants()) {
                if (candidate != value) {
                    return candidate;
                }
            }
            throw new IllegalStateException("no other value than " + value);
        }
    }

    @BeforeEach
    void setUp() {
        // only the flag of the returned detail reads the clock
        lenient().when(clock.instant()).thenReturn(Instant.parse("2026-12-13T02:00:00Z"));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(Field.class)
    void locked_changedValue_isRejectedAndNothingSaved(Field field) {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.changed.accept(request);
        // a non-contract change in the same request must be rejected with it
        request.setDueDate(LocalDate.of(2027, 1, 1));

        assertLocked(request);

        assertThat(project).usingRecursiveComparison().ignoringFields("customer")
                .isEqualTo(project(ProjectStep.CONFIRM_PRICE_CONFIRMED));
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService);
    }

    @ParameterizedTest
    @EnumSource(Field.class)
    void locked_sameValue_isAccepted(Field field) {
        Project project = stubUpdate(ProjectStep.BUILD);
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.same.accept(request);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, request);

        assertThat(result.isContractDataLocked()).isTrue();
        verify(projectRepository).save(project);
        verifyNoInteractions(projectActivityService);
    }

    @ParameterizedTest
    @EnumSource(Field.class)
    void unlocked_changedValue_isSaved(Field field) {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.changed.accept(request);

        ProjectDetailResponse result = projectService.updateProject(PROJECT_ID, request);

        assertThat(result.isContractDataLocked()).isFalse();
        verify(projectRepository).save(project);
        verify(projectActivityService).record(any(), any(), any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"BUILD", "HANDOVER"})
    void buildAndHandoverSteps_rejectContractChange(ProjectStep step) {
        Project project = stubUpdate(step);
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Renamed");

        assertLocked(request);

        assertThat(project.getName()).isEqualTo("Name");
        verify(projectRepository, never()).save(any(Project.class));
    }

    @Test
    void locked_nonContractFields_areSaved() {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setLinks(ProjectLinks.builder().repoLink("https://repo").build());
        request.setStatus(ProjectStatus.ACTIVE);
        request.setDueDate(LocalDate.of(2027, 1, 1));
        request.setTimeline(ProjectTimeline.ORIVO_ESTIMATE);
        request.setBudget(new BigDecimal("5000"));
        request.setStyleReferenceUrl("https://style");
        request.setContractType(ProjectContractType.FIXED_PRICE);

        projectService.updateProject(PROJECT_ID, request);

        assertThat(project.getLinks().getRepoLink()).isEqualTo("https://repo");
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(project.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(project.getBudget()).isEqualByComparingTo("5000");
        assertThat(project.getStyleReferenceUrl()).isEqualTo("https://style");
        verify(projectRepository).save(project);
    }

    @Test
    void lockIsEvaluatedAfterTheRowIsLockedAndReloaded() {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        // the customer confirmed concurrently: the reload reveals the locked step
        doAnswer(invocation -> {
            project.setStep(ProjectStep.CONFIRM_PRICE_CONFIRMED);
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Renamed");

        assertLocked(request);

        verify(projectRepository, never()).save(any(Project.class));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_PRICE_CONFIRMED"})
    void getProjectById_exposesContractDataLocked(ProjectStep step) {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project(step)));

        ProjectDetailResponse result = projectService.getProjectById(PROJECT_ID);

        assertThat(result.isContractDataLocked()).isEqualTo(step == ProjectStep.CONFIRM_PRICE_CONFIRMED);
    }

    /** Contract fields that can be cleared: how to clear them, empty the stored value, and read it back. */
    enum Clearable {
        ENTITY_TYPE(r -> r.readEntityType(""), p -> p.getEntity().setType(null), p -> p.getEntity().getType()),
        ENTITY_NAME(r -> r.setEntityName(""), p -> p.getEntity().setName(null), p -> p.getEntity().getName()),
        ENTITY_PHONE(r -> r.setEntityPhone(""), p -> p.getEntity().setPhone(null), p -> p.getEntity().getPhone()),
        ENTITY_EMAIL(r -> r.setEntityEmail(""), p -> p.getEntity().setEmail(""), p -> p.getEntity().getEmail()),
        ENTITY_ADDRESS(r -> r.setEntityAddress(" "), p -> p.getEntity().setAddress(null),
                p -> p.getEntity().getAddress()),
        ENTITY_TAX_ID(r -> r.setEntityTaxId(""), p -> p.getEntity().setTaxId(null), p -> p.getEntity().getTaxId()),
        ENTITY_TIMEZONE(r -> r.setEntityTimezone(""), p -> p.getEntity().setTimezone(null),
                p -> p.getEntity().getTimezone()),
        ENTITY_USER_POSITION(r -> r.setEntityUserPosition(""), p -> p.getEntity().setUserPosition(null),
                p -> p.getEntity().getUserPosition()),
        DESCRIPTION(r -> r.setDescription(""), p -> p.setDescription(null), Project::getDescription),
        CURRENT_WEBSITE_URL(r -> r.setCurrentWebsiteUrl(""), p -> p.setCurrentWebsiteUrl(""),
                Project::getCurrentWebsiteUrl),
        STYLE_DESCRIPTION(r -> r.setStyleDescription("  "), p -> p.setStyleDescription(null),
                Project::getStyleDescription),
        EXPECTED_USERS(r -> r.setExpectedUsers(""), p -> p.setExpectedUsers(null), Project::getExpectedUsers);

        private final Consumer<UpdateProjectRequest> clear;
        private final Consumer<Project> emptyStored;
        private final Function<Project, Object> read;

        Clearable(Consumer<UpdateProjectRequest> clear, Consumer<Project> emptyStored,
                  Function<Project, Object> read) {
            this.clear = clear;
            this.emptyStored = emptyStored;
            this.read = read;
        }
    }

    /** A non-individual entity must keep an address, so the address is only clearable for an individual. */
    private static void allowEmptyAddress(Clearable field, Project project) {
        if (field == Clearable.ENTITY_ADDRESS) {
            project.getEntity().setType(com.orivo.OS.entity.enums.EntityType.individual);
        }
    }

    @ParameterizedTest
    @EnumSource(Clearable.class)
    void locked_clearingAFilledContractField_isRejectedAndKept(Clearable field) {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        Object stored = field.read.apply(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.clear.accept(request);

        assertLocked(request);

        assertThat(field.read.apply(project)).isNotNull().isEqualTo(stored);
        verify(projectRepository, never()).save(any(Project.class));
    }

    @ParameterizedTest
    @EnumSource(Clearable.class)
    void locked_clearingAnAlreadyEmptyContractField_isAccepted(Clearable field) {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        field.emptyStored.accept(project);
        allowEmptyAddress(field, project);
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.clear.accept(request);

        projectService.updateProject(PROJECT_ID, request);

        verify(projectRepository).save(project);
    }

    @ParameterizedTest
    @EnumSource(Clearable.class)
    void unlocked_clearing_storesNullAndKeepsTheOtherFields(Clearable field) {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        allowEmptyAddress(field, project);
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        field.clear.accept(request);

        projectService.updateProject(PROJECT_ID, request);

        assertThat(field.read.apply(project)).isNull();
        for (Clearable other : Clearable.values()) {
            if (other != field) {
                assertThat(other.read.apply(project)).as(other.name()).isNotNull();
            }
        }
        verify(projectActivityService).record(any(), any(), any(), any());
    }

    @Test
    void locked_clearingNonContractFields_storesNull() {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_CONFIRMED);
        project.setBudget(new BigDecimal("5000"));
        project.setTimeline(ProjectTimeline.ORIVO_ESTIMATE);
        project.setDueDate(LocalDate.of(2027, 1, 1));
        project.setStyleReferenceUrl("https://style");
        project.setLinks(ProjectLinks.builder().repoLink("https://repo").boardLink("https://board").build());
        when(projectRepository.save(project)).thenReturn(project);
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.readBudget("");
        request.readTimeline("");
        request.readDueDate("");
        request.setStyleReferenceUrl("");
        request.setLinks(ProjectLinks.builder().repoLink("").build());

        projectService.updateProject(PROJECT_ID, request);

        assertThat(project.getBudget()).isNull();
        assertThat(project.getTimeline()).isNull();
        assertThat(project.getDueDate()).isNull();
        assertThat(project.getStyleReferenceUrl()).isNull();
        assertThat(project.getLinks().getRepoLink()).isNull();
        assertThat(project.getLinks().getBoardLink()).isEqualTo("https://board");
    }

    @Test
    void emptyRequest_keepsEveryOptionalValue() {
        Project project = stubUpdate(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        project.setBudget(new BigDecimal("5000"));
        project.setDueDate(LocalDate.of(2027, 1, 1));
        when(projectRepository.save(project)).thenReturn(project);

        projectService.updateProject(PROJECT_ID, new UpdateProjectRequest());

        for (Clearable field : Clearable.values()) {
            assertThat(field.read.apply(project)).as(field.name()).isNotNull();
        }
        assertThat(project.getBudget()).isEqualByComparingTo("5000");
        assertThat(project.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        verifyNoInteractions(projectActivityService);
    }

    private void assertLocked(UpdateProjectRequest request) {
        assertThatThrownBy(() -> projectService.updateProject(PROJECT_ID, request))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONTRACT_DATA_LOCKED);
    }

    private Project stubUpdate(ProjectStep step) {
        Project project = project(step);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(project.getCustomer()));
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        return project;
    }

    private Project project(ProjectStep step) {
        return Project.builder()
                .id(PROJECT_ID)
                .name("Name")
                .type(ProjectType.WEBSITE)
                .description("Desc")
                .currentWebsiteUrl("https://old.vn")
                .styleDescription("Minimal")
                .expectedUsers("100")
                .nda(false)
                .entity(ProjectEntityInfo.builder()
                        .type(EntityType.small)
                        .name("Company")
                        .phone("0901")
                        .email("a@b.vn")
                        .address("Street 1")
                        .taxId("031")
                        .timezone("Asia/Ho_Chi_Minh")
                        .userPosition("Director")
                        .build())
                .features(new ArrayList<>(List.of("Blog")))
                .featureSpecs(new ArrayList<>(List.of(new FeatureSpec("F", "d", "a"))))
                .nonFunctional(new ArrayList<>(List.of(new NonFunctionalRequirement("N", "r", "t"))))
                .step(step)
                .status(ProjectStatus.ACTIVE)
                .paid(BigDecimal.ZERO)
                .customer(User.builder().email(EMAIL).build())
                .build();
    }
}

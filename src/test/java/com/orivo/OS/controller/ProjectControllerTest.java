package com.orivo.OS.controller;

import org.springframework.mock.web.MockMultipartFile;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.mockito.Mockito.verify;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.orivo.OS.dto.request.CreateProjectRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectReferenceRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link ProjectController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectControllerTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectReferenceRepository projectReferenceRepository;
    @Mock
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProjectController projectController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private static final UUID PROJECT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PROJECT_ID_2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID PROJECT_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(projectController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/projects
    // -------------------------------------------------------------------------

    @Test
    void getMyProjects_returns200WithList() throws Exception {
        ProjectSummaryResponse summary = buildSummary(PROJECT_ID);
        when(projectService.getMyProjects()).thenReturn(List.of(summary));

        mockMvc.perform(get("/api/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Projects retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(PROJECT_ID.toString()))
                .andExpect(jsonPath("$.data[0].name").value("Test Project"));
    }

    @Test
    void getMyProjects_empty_returns200WithEmptyList() throws Exception {
        when(projectService.getMyProjects()).thenReturn(List.of());

        mockMvc.perform(get("/api/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    // -------------------------------------------------------------------------
    // POST /api/projects
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(ProjectType.class)
    void createProject_everyTypeAccepted_returns201WithSummary(ProjectType type) throws Exception {
        ProjectSummaryResponse summary = buildSummary(PROJECT_ID_2);
        when(projectService.createProject(any(), any())).thenReturn(summary);

        CreateProjectRequest req = new CreateProjectRequest();
        req.setName("New Project");
        req.setType(type);
        req.setDescription("Online shop for handmade goods");
        req.setBudget(new java.math.BigDecimal("2000"));

        String reqJson = objectMapper.writeValueAsString(req);
        org.springframework.mock.web.MockMultipartFile dataPart =
                new org.springframework.mock.web.MockMultipartFile("data", "", "application/json", reqJson.getBytes());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/projects").file(dataPart))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Project created successfully"))
                .andExpect(jsonPath("$.data.id").value(PROJECT_ID_2.toString()));
    }

    // -------------------------------------------------------------------------
    // POST /api/projects/{id}/references without files (BUG-018)
    // -------------------------------------------------------------------------

    @Test
    void addProjectReferences_noBody_returns400NoFilesProvided() throws Exception {
        stubNoFiles();

        mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/references"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ErrorCode.NO_FILES_PROVIDED.getMessage()));

        verify(projectService).addProjectReferences(PROJECT_ID, null);
    }

    @Test
    void addProjectReferences_multipartWithoutFilesPart_returns400NoFilesProvided() throws Exception {
        stubNoFiles();
        MockMultipartFile other = new MockMultipartFile("other", "a.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/projects/" + PROJECT_ID + "/references").file(other))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ErrorCode.NO_FILES_PROVIDED.getMessage()));

        verify(projectService).addProjectReferences(PROJECT_ID, null);
    }

    private void stubNoFiles() {
        when(projectService.addProjectReferences(PROJECT_ID, null))
                .thenThrow(new AppException(ErrorCode.NO_FILES_PROVIDED));
    }

    // -------------------------------------------------------------------------
    // GET /api/projects/{id}
    // -------------------------------------------------------------------------

    @Test
    void getProjectById_exists_returns200WithDetail() throws Exception {
        ProjectDetailResponse detail = buildDetail(PROJECT_ID);
        when(projectService.getProjectById(PROJECT_ID)).thenReturn(detail);

        mockMvc.perform(get("/api/projects/" + PROJECT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Project retrieved successfully"))
                .andExpect(jsonPath("$.data.id").value(PROJECT_ID.toString()));
    }

    @Test
    void getProjectById_notFound_returns404() throws Exception {
        when(projectService.getProjectById(PROJECT_ID_NOT_FOUND))
                .thenThrow(new AppException(ErrorCode.PROJECT_NOT_FOUND));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID_NOT_FOUND))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void getProjectById_forbiddenAccess_returns403() throws Exception {
        when(projectService.getProjectById(PROJECT_ID))
                .thenThrow(new AppException(ErrorCode.FORBIDDEN_ACCESS));

        mockMvc.perform(get("/api/projects/" + PROJECT_ID))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ProjectSummaryResponse buildSummary(UUID id) {
        return ProjectSummaryResponse.builder()
                .id(id)
                .code("ORV-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .step(ProjectStep.REQUIREMENT_ANALYSIS)
                .status(ProjectStatus.ACTIVE)
                .progress(8)
                .budget(new BigDecimal("2000"))
                .paid(BigDecimal.ZERO)
                .customerName("Customer")
                .build();
    }

    private ProjectDetailResponse buildDetail(UUID id) {
        return ProjectDetailResponse.builder()
                .id(id)
                .code("ORV-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .step(ProjectStep.REQUIREMENT_ANALYSIS)
                .status(ProjectStatus.ACTIVE)
                .progress(8)
                .budget(new BigDecimal("2000"))
                .paid(BigDecimal.ZERO)
                .customerName("Customer")
                .description("Test description")
                .build();
    }
}

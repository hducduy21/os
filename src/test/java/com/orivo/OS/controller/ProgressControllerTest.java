package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ProgressError;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.exception.ProgressValidationException;
import com.orivo.OS.service.ProjectProgressService;
import com.orivo.OS.service.ProjectProgressService.ProgressFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link ProgressController} and {@link AdminProgressController} (US-62).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProgressControllerTest {

    @Mock
    private ProjectProgressService service;

    private MockMvc mockMvc;
    private final UUID projectId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ProgressController(service), new AdminProgressController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void get_withoutData_returns200WithNullData() throws Exception {
        mockMvc.perform(get("/api/projects/{id}/progress", projectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.message").value("No progress data uploaded yet"));
    }

    @Test
    void upload_invalidData_returns400WithErrors() throws Exception {
        when(service.upload(eq(projectId), any(), eq(admin.getId()))).thenThrow(new ProgressValidationException(
                List.of(new ProgressError("sprint.tasks[3].status", "is required"))));

        mockMvc.perform(multipart(HttpMethod.PUT, "/api/admin/projects/{id}/progress", projectId)
                        .file(new MockMultipartFile("file", "p.json", "application/json", "{}".getBytes()))
                        .principal(new UsernamePasswordAuthenticationToken(admin, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PROGRESS_DATA"))
                .andExpect(jsonPath("$.data.errors[0].path").value("sprint.tasks[3].status"))
                .andExpect(jsonPath("$.data.errors[0].message").value("is required"));
    }

    @Test
    void upload_withoutUserPrincipal_returns401() throws Exception {
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/admin/projects/{id}/progress", projectId))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(service);
    }

    @Test
    void export_returnsNoStoreJsonAttachment() throws Exception {
        when(service.export(projectId)).thenReturn(new ProgressFile("ORV-1-progress.json", "{}".getBytes()));

        mockMvc.perform(get("/api/admin/projects/{id}/progress/export", projectId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/json"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"ORV-1-progress.json\""))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void export_withoutData_returns404() throws Exception {
        when(service.export(projectId)).thenThrow(new AppException(ErrorCode.PROGRESS_NOT_FOUND));

        mockMvc.perform(get("/api/admin/projects/{id}/progress/export", projectId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROGRESS_NOT_FOUND"));
    }

    @Test
    void sample_returnsAttachment() throws Exception {
        when(service.sample()).thenReturn(new ProgressFile("progress-sample.json", "{}".getBytes()));

        mockMvc.perform(get("/api/admin/progress/sample"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"progress-sample.json\""));
    }

    /** Role checks are declarative; the 403 mapping itself is covered by MethodSecurityDenialTest. */
    @Test
    void accessRulesAreDeclared() throws Exception {
        assertThat(AdminProgressController.class.getAnnotation(PreAuthorize.class).value())
                .isEqualTo("hasRole('ADMIN')");
        assertThat(AdminController.class.getAnnotation(PreAuthorize.class).value()).isEqualTo("hasRole('ADMIN')");
        assertThat(ProgressController.class.getMethod("getProgress", UUID.class)
                .getAnnotation(PreAuthorize.class).value())
                .isEqualTo("@resourceAccess.canAccessProject(#id, authentication)");
    }
}

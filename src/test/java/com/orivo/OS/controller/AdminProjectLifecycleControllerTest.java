package com.orivo.OS.controller;

import com.orivo.OS.dto.request.ProjectStatusReasonRequest;
import com.orivo.OS.dto.request.SetPointRateRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PointRateService;
import com.orivo.OS.service.ProjectBalanceInvoiceService;
import com.orivo.OS.service.ProjectLifecycleService;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link AdminProjectLifecycleController} (US-122..US-125).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AdminProjectLifecycleControllerTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private ProjectBalanceInvoiceService projectBalanceInvoiceService;
    @Mock
    private ProjectLifecycleService projectLifecycleService;
    @Mock
    private PointRateService pointRateService;

    @InjectMocks
    private AdminProjectLifecycleController controller;

    private final UUID projectId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();
    private final Authentication authentication = new UsernamePasswordAuthenticationToken(admin, null, List.of());

    @Test
    void controller_isAdminOnly() {
        assertThat(AdminProjectLifecycleController.class.getAnnotation(PreAuthorize.class).value())
                .isEqualTo("hasRole('ADMIN')");
    }

    @Test
    void issueBalanceInvoice_issuesThenReturnsTheRefreshedDetail() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().id(projectId).build();
        when(projectService.getProjectById(projectId)).thenReturn(detail);

        var response = controller.issueBalanceInvoice(projectId, authentication);

        assertThat(response.getBody().getData()).isSameAs(detail);
        InOrder order = inOrder(projectBalanceInvoiceService, projectService);
        order.verify(projectBalanceInvoiceService).issue(projectId, admin.getId());
        order.verify(projectService).getProjectById(projectId);
    }

    @Test
    void setPointRate_proposesThenReturnsTheRefreshedDetail() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().id(projectId).build();
        when(projectService.getProjectById(projectId)).thenReturn(detail);
        SetPointRateRequest request = new SetPointRateRequest();
        request.setPointRate(new BigDecimal("2.50"));

        var response = controller.setPointRate(projectId, request, authentication);

        assertThat(response.getBody().getData()).isSameAs(detail);
        InOrder order = inOrder(pointRateService, projectService);
        order.verify(pointRateService).propose(projectId, admin.getId(), new BigDecimal("2.50"));
        order.verify(projectService).getProjectById(projectId);
    }

    @Test
    void setPointRate_withoutAUserPrincipal_isUnauthorized() {
        assertUnauthorized(() -> controller.setPointRate(projectId, new SetPointRateRequest(), null));
        verifyNoInteractions(pointRateService);
    }

    @Test
    void completeProject_completesThenReturnsTheRefreshedDetail() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().id(projectId).build();
        when(projectService.getProjectById(projectId)).thenReturn(detail);

        var response = controller.completeProject(projectId, authentication);

        assertThat(response.getBody().getData()).isSameAs(detail);
        InOrder order = inOrder(projectLifecycleService, projectService);
        order.verify(projectLifecycleService).complete(projectId, admin.getId());
        order.verify(projectService).getProjectById(projectId);
    }

    @Test
    void actions_withoutAUserPrincipal_areUnauthorized() {
        Authentication anonymous = new UsernamePasswordAuthenticationToken("someone", null, List.of());

        for (Authentication caller : new Authentication[]{null, anonymous}) {
            assertUnauthorized(() -> controller.issueBalanceInvoice(projectId, caller));
            assertUnauthorized(() -> controller.completeProject(projectId, caller));
            assertUnauthorized(() -> controller.pauseProject(projectId, new ProjectStatusReasonRequest("r"), caller));
            assertUnauthorized(() -> controller.resumeProject(projectId, new ProjectStatusReasonRequest("r"), caller));
            assertUnauthorized(() -> controller.cancelProject(projectId, new ProjectStatusReasonRequest("r"), caller));
        }

        verifyNoInteractions(projectService, projectBalanceInvoiceService, projectLifecycleService);
    }

    private static void assertUnauthorized(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void pauseAndResume_passTheReasonThenReturnTheRefreshedDetail() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().id(projectId).build();
        when(projectService.getProjectById(projectId)).thenReturn(detail);

        var paused = controller.pauseProject(projectId, new ProjectStatusReasonRequest("stop"), authentication);
        var resumed = controller.resumeProject(projectId, new ProjectStatusReasonRequest("go"), authentication);

        assertThat(paused.getBody().getData()).isSameAs(detail);
        assertThat(resumed.getBody().getData()).isSameAs(detail);
        InOrder order = inOrder(projectLifecycleService, projectService);
        order.verify(projectLifecycleService).pause(projectId, admin.getId(), "stop");
        order.verify(projectService).getProjectById(projectId);
        order.verify(projectLifecycleService).resume(projectId, admin.getId(), "go");
        order.verify(projectService).getProjectById(projectId);
    }

    @Test
    void cancelProject_passesTheReasonThenReturnsTheRefreshedDetail() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().id(projectId).build();
        when(projectService.getProjectById(projectId)).thenReturn(detail);

        var response = controller.cancelProject(projectId, new ProjectStatusReasonRequest("stop"), authentication);

        assertThat(response.getBody().getData()).isSameAs(detail);
        InOrder order = inOrder(projectLifecycleService, projectService);
        order.verify(projectLifecycleService).cancel(projectId, admin.getId(), "stop");
        order.verify(projectService).getProjectById(projectId);
    }
}

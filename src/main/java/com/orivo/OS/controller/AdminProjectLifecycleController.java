package com.orivo.OS.controller;

import com.orivo.OS.dto.request.ProjectStatusReasonRequest;
import com.orivo.OS.dto.request.SetPointRateRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PointRateService;
import com.orivo.OS.service.ProjectBalanceInvoiceService;
import com.orivo.OS.service.ProjectLifecycleService;
import com.orivo.OS.service.ProjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST controller for the admin project lifecycle actions: rate per story point (SD-epic-17), balance invoice,
 * completion, pause, resume and cancel (SD-epic-13).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin/projects/{id}")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
public class AdminProjectLifecycleController {

    private final ProjectService projectService;
    private final ProjectBalanceInvoiceService projectBalanceInvoiceService;
    private final ProjectLifecycleService projectLifecycleService;
    private final PointRateService pointRateService;

    /**
     * Sets or revises the rate per story point of an ACTIVE continuous project (US-137); the customer confirms it.
     *
     * @param id             the project ID
     * @param request        the rate in the project currency
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail wrapped in ApiResponse
     */
    @PatchMapping("/point-rate")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> setPointRate(
            @PathVariable UUID id,
            @RequestBody SetPointRateRequest request,
            Authentication authentication) {
        log.info("setPointRate - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        pointRateService.propose(id, admin.getId(), request.getPointRate());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("setPointRate - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Rate per story point set successfully"));
    }

    /**
     * Issues the final balance invoice of an ACTIVE project already at HANDOVER (US-122). No request body.
     *
     * @param id             the project ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail wrapped in ApiResponse
     */
    @PostMapping("/balance-invoice")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> issueBalanceInvoice(
            @PathVariable UUID id,
            Authentication authentication) {
        log.info("issueBalanceInvoice - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        projectBalanceInvoiceService.issue(id, admin.getId());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("issueBalanceInvoice - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Balance invoice issued successfully"));
    }

    /**
     * Completes an ACTIVE project at HANDOVER whose own invoices are all paid (US-123). No request body.
     *
     * @param id             the project ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail (status {@code COMPLETED}) wrapped in ApiResponse
     */
    @PostMapping("/complete")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> completeProject(
            @PathVariable UUID id,
            Authentication authentication) {
        log.info("completeProject - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        projectLifecycleService.complete(id, admin.getId());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("completeProject - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Project completed successfully"));
    }

    /**
     * Pauses an ACTIVE project at any step (US-124). The reason is shown to the customer.
     *
     * @param id             the project ID
     * @param request        the reason (trimmed, 1..1000 characters)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail (status {@code PAUSED}) wrapped in ApiResponse
     */
    @PostMapping("/pause")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> pauseProject(
            @PathVariable UUID id,
            @Valid @RequestBody ProjectStatusReasonRequest request,
            Authentication authentication) {
        log.info("pauseProject - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        projectLifecycleService.pause(id, admin.getId(), request.getReason());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("pauseProject - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Project paused successfully"));
    }

    /**
     * Resumes a PAUSED project at the same step (US-124). The reason is shown to the customer.
     *
     * @param id             the project ID
     * @param request        the reason (trimmed, 1..1000 characters)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail (status {@code ACTIVE}) wrapped in ApiResponse
     */
    @PostMapping("/resume")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> resumeProject(
            @PathVariable UUID id,
            @Valid @RequestBody ProjectStatusReasonRequest request,
            Authentication authentication) {
        log.info("resumeProject - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        projectLifecycleService.resume(id, admin.getId(), request.getReason());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("resumeProject - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Project resumed successfully"));
    }

    /**
     * Cancels an ACTIVE or PAUSED project at any step (US-125); final. Unpaid invoices are cancelled, except
     * period invoices, which stay payable (US-141); paid money is not refunded. The reason is shown to the customer.
     *
     * @param id             the project ID
     * @param request        the reason (trimmed, 1..1000 characters)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the refreshed project detail (status {@code CANCELLED}) wrapped in ApiResponse
     */
    @PostMapping("/cancel")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> cancelProject(
            @PathVariable UUID id,
            @Valid @RequestBody ProjectStatusReasonRequest request,
            Authentication authentication) {
        log.info("cancelProject - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        projectLifecycleService.cancel(id, admin.getId(), request.getReason());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("cancelProject - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Project cancelled successfully"));
    }
}

package com.orivo.OS.controller;

import com.orivo.OS.dto.request.AssignLeadRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.dto.request.SetPriceRequest;
import com.orivo.OS.dto.request.TransferRejectionRequest;
import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.AdminDashboardResponse;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ClientSummaryResponse;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.controller.support.StrictEnumPropertyEditor;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.AdminService;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.ProjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for admin-only operations on projects and invoices.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final ProjectService projectService;
    private final InvoiceService invoiceService;
    private final AdminService adminService;
    private final ContractService contractService;

    /**
     * Returns aggregated statistics and feeds for the admin dashboard overview screen.
     *
     * @return the admin dashboard response wrapped in ApiResponse
     */
    @GetMapping("/dashboard")
    public ResponseEntity<ApiResponse<AdminDashboardResponse>> getDashboard() {
        log.info("getDashboard - start");
        AdminDashboardResponse dashboard = adminService.getDashboard();
        log.info("getDashboard - end");
        return ResponseEntity.ok(ApiResponse.success(dashboard, "Dashboard retrieved successfully"));
    }

    /**
     * Returns every customer account with aggregated project and spend statistics.
     *
     * @return list of client summaries wrapped in ApiResponse
     */
    @GetMapping("/clients")
    public ResponseEntity<ApiResponse<List<ClientSummaryResponse>>> getAllClients() {
        log.info("getAllClients - start");
        List<ClientSummaryResponse> clients = adminService.getAllClients();
        log.info("getAllClients - end");
        return ResponseEntity.ok(ApiResponse.success(clients, "Clients retrieved successfully"));
    }

    /**
     * Binds the {@code stage} and invoice {@code status} filters strictly (exact name, empty rejected) so an invalid
     * filter becomes 400 {@code INVALID_REQUEST_PARAMETER} instead of silently meaning "all".
     *
     * @param binder the web data binder of the current request
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.registerCustomEditor(ProjectStage.class, new StrictEnumPropertyEditor<>(ProjectStage.class));
        binder.registerCustomEditor(InvoiceStatus.class, new StrictEnumPropertyEditor<>(InvoiceStatus.class));
    }

    /**
     * Returns all projects in the system, optionally only those in the given stage (US-31).
     *
     * @param stage optional stage filter; absent returns every project
     * @return list of project summaries wrapped in ApiResponse
     */
    @GetMapping("/projects")
    public ResponseEntity<ApiResponse<List<ProjectSummaryResponse>>> getAllProjects(
            @RequestParam(name = "stage", required = false) ProjectStage stage) {
        log.info("getAllProjects - start");
        List<ProjectSummaryResponse> projects = projectService.getAllProjects(stage);
        log.info("getAllProjects - end");
        return ResponseEntity.ok(ApiResponse.success(projects, "All projects retrieved successfully"));
    }

    /**
     * Partially updates a project's data. Only non-null fields in the request are applied.
     *
     * @param id      the project ID
     * @param request the fields to change
     * @return updated project detail wrapped in ApiResponse
     */
    @PatchMapping("/projects/{id}")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> updateProject(
            @PathVariable UUID id,
            @RequestBody @Valid UpdateProjectRequest request) {
        log.info("updateProject - start");
        ProjectDetailResponse project = projectService.updateProject(id, request);
        log.info("updateProject - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Project updated successfully"));
    }

    /**
     * Advances the given project to the next lifecycle stage.
     *
     * @param id the project ID
     * @return updated project summary wrapped in ApiResponse
     */
    @PatchMapping("/projects/{id}/stage")
    public ResponseEntity<ApiResponse<ProjectSummaryResponse>> advanceStage(@PathVariable UUID id) {
        log.info("advanceStage - start");
        ProjectSummaryResponse project = projectService.advanceStage(id);
        log.info("advanceStage - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Project stage advanced successfully"));
    }

    /**
     * Assigns a lead to the given project.
     *
     * @param id      the project ID
     * @param request the assign lead request
     * @return updated project summary wrapped in ApiResponse
     */
    @PostMapping("/projects/{id}/lead")
    public ResponseEntity<ApiResponse<ProjectSummaryResponse>> assignLead(
            @PathVariable UUID id,
            @RequestBody @Valid AssignLeadRequest request) {
        log.info("assignLead - start");
        ProjectSummaryResponse project = projectService.assignLead(id, request);
        log.info("assignLead - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Lead assigned successfully"));
    }

    /**
     * Sets or revises the estimated price on a project; the customer must then confirm it
     * before the 50% deposit invoice is created.
     *
     * @param id      the project ID
     * @param request the price to set
     * @return updated project summary wrapped in ApiResponse
     */
    @PatchMapping("/projects/{id}/price")
    public ResponseEntity<ApiResponse<ProjectSummaryResponse>> setPrice(
            @PathVariable UUID id,
            @RequestBody SetPriceRequest request) {
        log.info("setPrice - start");
        ProjectSummaryResponse project = projectService.setPrice(id, request);
        log.info("setPrice - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Price set successfully"));
    }

    /**
     * Generates (or retries generating) the contract PDF of a project. Idempotent: allowed only at step
     * {@code CONFIRM_PRICE_CONFIRMED} or {@code CONFIRM_CONTRACT_GENERATING}, so a second call after success
     * fails with {@code INVALID_STEP} and never creates a second file or notification.
     *
     * @param id the project ID
     * @return the refreshed project detail wrapped in ApiResponse
     */
    @PostMapping("/projects/{id}/contract/generate")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> generateContract(@PathVariable UUID id) {
        log.info("generateContract - start: project={}", id);
        contractService.generate(id);
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("generateContract - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Contract generated successfully"));
    }

    /**
     * Signs the contract as Orivo (US-23, SD-epic-3 §22.3): allowed only at step
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} (or, for a contract signed before US-116, at
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} once verified); draws the signature at {@code orivo_sign_place}, moves the step to {@code BUILD}
     * (US-67) in one transaction.
     *
     * @param id             the project ID
     * @param request        the signature request
     * @param authentication the current authentication (principal is the signing admin {@link User})
     * @return the refreshed project detail (step {@code BUILD})
     */
    @PostMapping("/projects/{id}/contract/orivo-sign")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> orivoSign(
            @PathVariable UUID id,
            @RequestBody(required = false) OrivoSignRequest request,
            Authentication authentication) {
        log.info("orivoSign - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        contractService.orivoSign(id, admin.getId(), request);
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("orivoSign - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Contract signed by Orivo successfully"));
    }

    /**
     * Records that the customer's identity was verified outside the system, before the customer signs (US-116,
     * SD-epic-3 §24.2): step -> {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} and the owner is notified. A repeated
     * call keeps the first verification and returns the same body.
     *
     * @param id             the project ID
     * @param request        method, note and the document revision on screen
     * @param authentication the current authentication (principal is the verifying admin {@link User})
     * @return the refreshed project detail ({@code identityVerifiedAt} set)
     */
    @PostMapping("/projects/{id}/contract/identity-verification")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> verifyIdentity(
            @PathVariable UUID id,
            @RequestBody IdentityVerificationRequest request,
            Authentication authentication) {
        log.info("verifyIdentity - start: project={}", id);
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        contractService.verifyIdentity(id, admin.getId(), request);
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("verifyIdentity - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Identity verified"));
    }

    /**
     * Returns the invoices of all customers.
     *
     * @param status only invoices with this status (US-133); absent = all
     * @return list of invoice responses wrapped in ApiResponse
     */
    @GetMapping("/invoices")
    public ResponseEntity<ApiResponse<List<InvoiceResponse>>> getAllInvoices(
            @RequestParam(required = false) InvoiceStatus status) {
        log.info("getAllInvoices - start");
        List<InvoiceResponse> invoices = invoiceService.getAllInvoices(status);
        log.info("getAllInvoices - end");
        return ResponseEntity.ok(ApiResponse.success(invoices, "All invoices retrieved successfully"));
    }

    /**
     * Confirms payment receipt for a specific invoice.
     *
     * @param id the invoice ID
     * @return updated invoice response wrapped in ApiResponse
     */
    @PatchMapping("/invoices/{id}/confirm")
    public ResponseEntity<ApiResponse<InvoiceResponse>> confirmPayment(@PathVariable UUID id) {
        log.info("confirmPayment - start");
        InvoiceResponse invoice = invoiceService.confirmPayment(id);
        log.info("confirmPayment - end");
        return ResponseEntity.ok(ApiResponse.success(invoice, "Payment confirmed successfully"));
    }

    /**
     * Returns a reported SWIFT transfer as not received (US-133). The reason is shown to the customer.
     *
     * @param id      the invoice ID
     * @param request the reason (trimmed, 1..1000 characters)
     * @return the invoice, unpaid again, wrapped in ApiResponse
     */
    @PostMapping("/invoices/{id}/transfer-rejection")
    public ResponseEntity<ApiResponse<InvoiceResponse>> rejectTransfer(
            @PathVariable UUID id,
            @Valid @RequestBody TransferRejectionRequest request) {
        log.info("rejectTransfer - start");
        InvoiceResponse invoice = invoiceService.rejectTransfer(id, request.getReason());
        log.info("rejectTransfer - end");
        return ResponseEntity.ok(ApiResponse.success(invoice, "Transfer returned as not received"));
    }
}

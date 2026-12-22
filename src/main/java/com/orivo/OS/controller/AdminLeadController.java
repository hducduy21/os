package com.orivo.OS.controller;

import com.orivo.OS.controller.support.StrictEnumPropertyEditor;
import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.request.SendLeadEmailRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadPage;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ProjectLeadService;
import com.orivo.OS.service.ProjectLeadShareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Admin endpoints of project leads (epic-10, SD-epic-10 §6.1). ADMIN only through the {@code /api/admin/**} rule of
 * {@code SecurityConfig} (customer 403, anonymous 401). No business logic here; never log request data.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin/leads")
@RequiredArgsConstructor
@Slf4j
public class AdminLeadController {

    private final ProjectLeadService leadService;
    private final ProjectLeadShareService shareService;

    /**
     * Binds the enum filters strictly, so an unknown or empty value is 400 {@code INVALID_REQUEST_PARAMETER}.
     *
     * @param binder the web data binder of the current request
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.registerCustomEditor(ProjectLeadStatus.class, new StrictEnumPropertyEditor<>(ProjectLeadStatus.class));
        binder.registerCustomEditor(ProjectLeadSource.class, new StrictEnumPropertyEditor<>(ProjectLeadSource.class));
    }

    /**
     * Lists leads, newest first (US-101).
     *
     * @param status optional status filter
     * @param source optional source filter
     * @param q      optional search text
     * @param page   zero-based page index
     * @param size   page size, 1 to 100
     * @return 200 with the page
     */
    @GetMapping
    public ResponseEntity<ApiResponse<ProjectLeadPage>> list(
            @RequestParam(required = false) ProjectLeadStatus status,
            @RequestParam(required = false) ProjectLeadSource source,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        log.info("list - start");
        ProjectLeadPage result = leadService.list(status, source, q, page, size);
        log.info("list - end");
        return ResponseEntity.ok(ApiResponse.success(result, "Project leads retrieved successfully"));
    }

    /**
     * Creates a lead for an unregistered customer (US-101).
     *
     * @param request        the lead data
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 201 with the created lead
     */
    @PostMapping
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> create(@Valid @RequestBody ProjectLeadRequest request,
                                                                 Authentication authentication) {
        log.info("create - start");
        ProjectLeadDetail detail = leadService.create(request, callerId(authentication));
        log.info("create - end: lead={}", detail.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(detail, "Project lead created successfully"));
    }

    /**
     * Returns one lead with all its data (US-101).
     *
     * @param id the lead id
     * @return 200 with the lead
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> get(@PathVariable UUID id) {
        log.info("get - start: lead={}", id);
        ProjectLeadDetail detail = leadService.get(id);
        log.info("get - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Project lead retrieved successfully"));
    }

    /**
     * Replaces all editable data of an open lead (US-102).
     *
     * @param id             the lead id
     * @param request        the full new data
     * @param authentication the current admin
     * @return 200 with the lead
     */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> update(@PathVariable UUID id,
                                                                 @Valid @RequestBody ProjectLeadRequest request,
                                                                 Authentication authentication) {
        log.info("update - start: lead={}", id);
        ProjectLeadDetail detail = leadService.update(id, request, callerId(authentication));
        log.info("update - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Project lead updated successfully"));
    }

    /**
     * Cancels an open lead (US-102).
     *
     * @param id             the lead id
     * @param authentication the current admin
     * @return 200 with the lead
     */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> cancel(@PathVariable UUID id,
                                                                 Authentication authentication) {
        log.info("cancel - start: lead={}", id);
        ProjectLeadDetail detail = leadService.cancel(id, callerId(authentication));
        log.info("cancel - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Project lead cancelled"));
    }

    /**
     * Creates the share link, or returns the existing one (US-103).
     *
     * @param id the lead id
     * @return 200 with the lead
     */
    @PostMapping("/{id}/link")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> createLink(@PathVariable UUID id) {
        log.info("createLink - start: lead={}", id);
        ProjectLeadDetail detail = shareService.createLink(id);
        log.info("createLink - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Share link ready"));
    }

    /**
     * Extends the share link, same URL (US-103).
     *
     * @param id the lead id
     * @return 200 with the lead
     */
    @PostMapping("/{id}/link/renew")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> renewLink(@PathVariable UUID id) {
        log.info("renewLink - start: lead={}", id);
        ProjectLeadDetail detail = shareService.renewLink(id);
        log.info("renewLink - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Share link renewed"));
    }

    /**
     * Replaces the share link by a new URL; the old one stops working (US-103).
     *
     * @param id the lead id
     * @return 200 with the lead
     */
    @PostMapping("/{id}/link/regenerate")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> regenerateLink(@PathVariable UUID id) {
        log.info("regenerateLink - start: lead={}", id);
        ProjectLeadDetail detail = shareService.regenerateLink(id);
        log.info("regenerateLink - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Share link regenerated"));
    }

    /**
     * Revokes the share link; idempotent (US-103).
     *
     * @param id the lead id
     * @return 200 with the lead
     */
    @DeleteMapping("/{id}/link")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> revokeLink(@PathVariable UUID id) {
        log.info("revokeLink - start: lead={}", id);
        ProjectLeadDetail detail = shareService.revokeLink(id);
        log.info("revokeLink - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Share link revoked"));
    }

    /**
     * Emails the project summary and link to the lead's contact (US-104).
     *
     * @param id      the lead id
     * @param request optional language
     * @return 200 with the lead; sending is asynchronous
     */
    @PostMapping("/{id}/send-email")
    public ResponseEntity<ApiResponse<ProjectLeadDetail>> sendEmail(
            @PathVariable UUID id, @RequestBody(required = false) SendLeadEmailRequest request) {
        log.info("sendEmail - start: lead={}", id);
        ProjectLeadDetail detail = shareService.sendEmail(id, request == null ? null : request.getLanguage());
        log.info("sendEmail - end: lead={}", id);
        return ResponseEntity.ok(ApiResponse.success(detail, "Email queued"));
    }

    private static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}

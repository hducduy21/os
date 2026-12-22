package com.orivo.OS.controller;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ProjectLeadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

    private static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}

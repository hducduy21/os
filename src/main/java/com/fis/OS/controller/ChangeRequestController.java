package com.fis.OS.controller;

import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.ChangeRequestDetail;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.ChangeRequestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Change Requests of a project for its owner and admins (epic-4, SD-epic-4-change-request §7): creation by the
 * owner and the read endpoints. No business logic here.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class ChangeRequestController {

    private final ChangeRequestService changeRequestService;

    /**
     * Creates a Change Request on the caller's project (US-24). Owner only (ADMIN and other customers 403,
     * anonymous 401). Multipart fields {@code title}, {@code description} and optional {@code files} parts;
     * {@code consumes} is intentionally not restricted and every part is optional so missing values reach the
     * service's validation (400 {@code VALIDATION_ERROR}) instead of a framework error.
     *
     * @param id             the project ID
     * @param title          the CR title (<= 255 characters)
     * @param description    the CR description (<= 10000 characters)
     * @param files          optional attachments (<= 10; PNG, JPEG, PDF; <= 20 MB each)
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return 201 with the created CR
     */
    @PostMapping("/projects/{id}/change-requests")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> createChangeRequest(
            @PathVariable UUID id,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "description", required = false) String description,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            Authentication authentication) {
        log.info("createChangeRequest - start: project={}", id);
        ChangeRequestDetail detail = changeRequestService.create(id, callerId(authentication), title, description,
                files);
        log.info("createChangeRequest - end: project={} cr={}", id, detail.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(detail, "Change request created"));
    }

    private static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}

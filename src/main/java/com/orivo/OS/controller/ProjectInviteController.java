package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectInviteClaimResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ProjectLeadClaimService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Activation of a shared project by a signed-in customer (US-105, SD-epic-10 §6.3). Never log the token header.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/project-invite")
@RequiredArgsConstructor
@Slf4j
public class ProjectInviteController {

    private final ProjectLeadClaimService claimService;

    /**
     * Creates the customer's project from the shared lead.
     *
     * @param token          the share token
     * @param authentication the current customer
     * @return 200 with the project id
     */
    @PostMapping("/claim")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ApiResponse<ProjectInviteClaimResponse>> claim(
            @RequestHeader(name = PublicLeadController.INVITE_TOKEN_HEADER, required = false) String token,
            Authentication authentication) {
        log.info("claim - start");
        if (!(authentication.getPrincipal() instanceof User customer)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        ProjectInviteClaimResponse result = claimService.claim(token, customer.getId());
        log.info("claim - end: created={}", result.created());
        return ResponseEntity.ok(ApiResponse.success(result, "Project activated successfully"));
    }
}

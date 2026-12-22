package com.orivo.OS.controller;

import com.orivo.OS.dto.request.WebsiteLeadRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectInviteView;
import com.orivo.OS.entity.User;
import com.orivo.OS.service.ProjectInviteService;
import com.orivo.OS.service.WebsiteLeadService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Public endpoints of project leads (epic-10, SD-epic-10 §6.2). Each one is permitted by its exact method and path in
 * {@code SecurityConfig}; a bearer token is optional. Never log the token header, request data or client address.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
@Slf4j
public class PublicLeadController {

    /** Header carrying the share token (never a query parameter: those end up in access logs). */
    public static final String INVITE_TOKEN_HEADER = "X-Invite-Token";

    private final ProjectInviteService inviteService;
    private final WebsiteLeadService websiteLeadService;

    /**
     * Returns the public view of a shared project (US-103).
     *
     * @param token          the share token
     * @param authentication the current authentication; anonymous visitors have no {@link User} principal
     * @param httpRequest    the servlet request; {@code getRemoteAddr()} is the rate limit address
     * @return 200 with the view, never cached
     */
    @GetMapping("/project-invite")
    public ResponseEntity<ApiResponse<ProjectInviteView>> getInvite(
            @RequestHeader(name = INVITE_TOKEN_HEADER, required = false) String token,
            Authentication authentication, HttpServletRequest httpRequest) {
        log.info("getInvite - start");
        ProjectInviteView view = inviteService.view(token, httpRequest.getRemoteAddr(), viewerId(authentication));
        log.info("getInvite - end");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(view, "Project invite retrieved successfully"));
    }

    /**
     * Stores a project request of the home page form (US-107). The response is the same when the honeypot was filled.
     *
     * @param request     the form data
     * @param httpRequest the servlet request; {@code getRemoteAddr()} is the rate limit address
     * @return 201 without data
     */
    @PostMapping("/project-leads")
    public ResponseEntity<ApiResponse<Void>> submitLead(@Valid @RequestBody WebsiteLeadRequest request,
                                                        HttpServletRequest httpRequest) {
        log.info("submitLead - start");
        websiteLeadService.submit(request, httpRequest.getRemoteAddr());
        log.info("submitLead - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(null, "Project request received"));
    }

    private static UUID viewerId(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof User user ? user.getId() : null;
    }
}

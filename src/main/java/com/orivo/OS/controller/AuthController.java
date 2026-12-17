package com.orivo.OS.controller;

import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.dto.request.LoginRequest;
import com.orivo.OS.dto.request.RefreshTokenRequest;
import com.orivo.OS.dto.request.RegisterRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.service.AuthService;
import com.orivo.OS.service.GoogleAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller exposing authentication endpoints for login, registration,
 * token refresh, and logout.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;

    /**
     * Authenticates or registers a user via Google OAuth2 authorization code flow.
     * The frontend handles the Google consent screen and sends the resulting code here.
     *
     * @param request the authorization code and the redirect URI used by the frontend
     * @return 200 with JWT and refresh tokens on success
     */
    @PostMapping("/google")
    public ResponseEntity<ApiResponse<AuthResponse>> googleAuth(@Valid @RequestBody GoogleAuthRequest request) {
        log.info("googleAuth - start");
        AuthResponse response = googleAuthService.googleAuth(request);
        log.info("googleAuth - end");
        return ResponseEntity.ok(ApiResponse.success(response, "Google authentication successful"));
    }

    /**
     * Authenticates a user and returns JWT and refresh tokens.
     *
     * Throttled per email and per client IP (US-7): 429 {@code TOO_MANY_LOGIN_ATTEMPTS} + {@code Retry-After}.
     *
     * @param request     login credentials (email + password)
     * @param httpRequest the servlet request; {@code getRemoteAddr()} is the throttle IP (no {@code X-Forwarded-For})
     * @return 200 with both tokens on success
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request,
                                                           HttpServletRequest httpRequest) {
        log.info("login - start");
        AuthResponse response = authService.login(request, httpRequest.getRemoteAddr());
        log.info("login - end");
        return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
    }

    /**
     * Registers a new customer account and returns JWT and refresh tokens.
     *
     * @param request registration details (email, password, name, phone, company)
     * @return 201 with both tokens on success
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        log.info("register - start");
        AuthResponse response = authService.register(request);
        log.info("register - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Registration successful"));
    }

    /**
     * Issues a new access + refresh pair of the same session (old refresh token not revoked).
     *
     * @param request the current refresh token
     * @return 200 with new access token and rotated refresh token
     */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        log.info("refreshToken - start");
        AuthResponse response = authService.refreshToken(request);
        log.info("refreshToken - end");
        return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed successfully"));
    }

    /**
     * Acknowledges a logout; always 200, nothing is revoked server-side (stateless tokens, US-5).
     *
     * @param request the client's refresh token (not inspected)
     * @return 200 always
     */
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@Valid @RequestBody RefreshTokenRequest request) {
        log.info("logout - start");
        authService.logout(request);
        log.info("logout - end");
        return ResponseEntity.ok(ApiResponse.success(null, "Logged out successfully"));
    }
}

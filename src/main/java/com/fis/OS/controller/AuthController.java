package com.fis.OS.controller;

import com.fis.OS.dto.request.LoginRequest;
import com.fis.OS.dto.request.RefreshTokenRequest;
import com.fis.OS.dto.request.RegisterRequest;
import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.AuthResponse;
import com.fis.OS.service.AuthService;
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

    /**
     * Authenticates a user and returns JWT and refresh tokens.
     *
     * @param request login credentials (email + password)
     * @return 200 with both tokens on success
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@RequestBody LoginRequest request) {
        log.info("login - start");
        AuthResponse response = authService.login(request);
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
    public ResponseEntity<ApiResponse<AuthResponse>> register(@RequestBody RegisterRequest request) {
        log.info("register - start");
        AuthResponse response = authService.register(request);
        log.info("register - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Registration successful"));
    }

    /**
     * Issues a new access token and rotates the refresh token.
     *
     * @param request the current refresh token
     * @return 200 with new access token and rotated refresh token
     */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refreshToken(@RequestBody RefreshTokenRequest request) {
        log.info("refreshToken - start");
        AuthResponse response = authService.refreshToken(request);
        log.info("refreshToken - end");
        return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed successfully"));
    }

    /**
     * Revokes the refresh token, ending the current session.
     *
     * @param request the refresh token to revoke
     * @return 200 on successful logout
     */
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@RequestBody RefreshTokenRequest request) {
        log.info("logout - start");
        authService.logout(request);
        log.info("logout - end");
        return ResponseEntity.ok(ApiResponse.success(null, "Logged out successfully"));
    }
}

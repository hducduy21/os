package com.orivo.OS.service;

import com.orivo.OS.dto.request.LoginRequest;
import com.orivo.OS.dto.request.RefreshTokenRequest;
import com.orivo.OS.dto.request.RegisterRequest;
import com.orivo.OS.dto.response.AuthResponse;

/**
 * Contract for authentication operations.
 *
 * @author Claude Code
 */
public interface AuthService {

    /**
     * Authenticates a user with email and password, throttled per email and per client IP (US-7).
     *
     * @param request  login credentials
     * @param clientIp the client IP ({@code request.getRemoteAddr()}, no {@code X-Forwarded-For})
     * @return a JWT token along with basic user info
     */
    AuthResponse login(LoginRequest request, String clientIp);

    /**
     * Registers a new customer account.
     *
     * @param request registration details
     * @return a JWT token along with the created user's info
     */
    AuthResponse register(RegisterRequest request);

    /**
     * Exchanges a refresh token for a new pair of the same session; the old token is not revoked.
     *
     * @param request the current refresh token
     * @return new access token and new refresh token
     */
    AuthResponse refreshToken(RefreshTokenRequest request);

    /**
     * Acknowledges a logout; always succeeds and revokes nothing server-side (stateless tokens).
     *
     * @param request the client's refresh token (not inspected)
     */
    void logout(RefreshTokenRequest request);
}

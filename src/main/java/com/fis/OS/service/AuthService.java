package com.fis.OS.service;

import com.fis.OS.dto.request.LoginRequest;
import com.fis.OS.dto.request.RefreshTokenRequest;
import com.fis.OS.dto.request.RegisterRequest;
import com.fis.OS.dto.response.AuthResponse;

/**
 * Contract for authentication operations.
 *
 * @author Claude Code
 */
public interface AuthService {

    /**
     * Authenticates a user with email and password.
     *
     * @param request login credentials
     * @return a JWT token along with basic user info
     */
    AuthResponse login(LoginRequest request);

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

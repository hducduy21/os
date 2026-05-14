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
     * Validates the refresh token, issues a new access token, and rotates the refresh token.
     *
     * @param request the current refresh token
     * @return new access token and rotated refresh token
     */
    AuthResponse refreshToken(RefreshTokenRequest request);

    /**
     * Revokes the refresh token, effectively logging the user out of the current session.
     *
     * @param request the refresh token to revoke
     */
    void logout(RefreshTokenRequest request);
}

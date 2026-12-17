package com.orivo.OS.service;

import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.dto.response.AuthResponse;

/**
 * Contract for Google OAuth2 authentication.
 *
 * @author Claude Code
 */
public interface GoogleAuthService {

    /**
     * Exchanges a Google OAuth2 authorization code for our application's JWT and refresh token.
     * Automatically registers new users on first login.
     *
     * @param request the authorization code and redirect URI sent by the frontend
     * @return access and refresh tokens along with user details
     */
    AuthResponse googleAuth(GoogleAuthRequest request);
}

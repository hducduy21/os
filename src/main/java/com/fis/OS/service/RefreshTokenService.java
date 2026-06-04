package com.fis.OS.service;

import com.fis.OS.entity.User;

/**
 * Contract for stateless JWT refresh token operations.
 *
 * @author Claude Code
 */
public interface RefreshTokenService {

    /**
     * Generates a JWT refresh token for the given user.
     *
     * @param user the user to issue a token for
     * @return a signed JWT refresh token string
     */
    String createRefreshToken(User user);

    /**
     * Validates the refresh token signature and expiry, then returns the owning user.
     * Throws {@link com.fis.OS.exception.AppException} on invalid, expired, or wrong-type tokens.
     *
     * @param token the JWT refresh token string
     * @return the user identified by the token
     */
    User validateRefreshToken(String token);
}

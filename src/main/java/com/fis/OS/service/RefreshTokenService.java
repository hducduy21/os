package com.fis.OS.service;

import com.fis.OS.entity.RefreshToken;
import com.fis.OS.entity.User;

import java.util.Optional;

/**
 * Contract for refresh token lifecycle management.
 *
 * @author Claude Code
 */
public interface RefreshTokenService {

    /**
     * Creates a new refresh token for the user, replacing any existing one.
     *
     * @param user the user to issue a token for
     * @return the persisted refresh token
     */
    RefreshToken createRefreshToken(User user);

    /**
     * Asserts that the token has not expired. Deletes and throws if it has.
     *
     * @param token the refresh token to check
     * @return the same token if still valid
     */
    RefreshToken verifyExpiration(RefreshToken token);

    /**
     * Looks up a refresh token by its string value.
     *
     * @param token the token string
     * @return an Optional containing the token if found
     */
    Optional<RefreshToken> findByToken(String token);

    /**
     * Deletes all refresh tokens for the given user (logout / revoke).
     *
     * @param user the user whose tokens should be revoked
     */
    void deleteByUser(User user);
}

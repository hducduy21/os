package com.orivo.OS.service;

import com.orivo.OS.entity.User;

/**
 * Contract for stateless JWT refresh token operations (US-5, SD-epic-1 §3 US-5 / §4.2).
 * <p>
 * Nothing is persisted: a refresh token is valid until its own {@code exp}, which never exceeds
 * {@code auth_time + app.jwt.max-session}. Refreshing returns a new pair carrying the same
 * {@code auth_time}; the old refresh token is not revoked.
 *
 * @author Claude Code
 */
public interface RefreshTokenService {

    /**
     * Issues a refresh token for a new session ({@code auth_time = now}); used by login, register
     * and Google sign-in.
     *
     * @param user the user to issue a token for
     * @return a signed JWT refresh token string
     */
    String issue(User user);

    /**
     * Verifies a refresh token and issues a new access + refresh pair for the same session.
     *
     * @param rawRefreshToken the refresh token posted by the client
     * @return the user and the new token pair
     * @throws com.orivo.OS.exception.AppException 401 {@code INVALID_TOKEN} (malformed, bad signature,
     *         not a refresh token, legacy token without {@code jti}/{@code auth_time}),
     *         401 {@code REFRESH_TOKEN_EXPIRED} (JWT expired or session cap reached),
     *         401 {@code REFRESH_TOKEN_NOT_FOUND} (user gone),
     *         403 {@code ACCOUNT_BANNED}/{@code ACCOUNT_DISABLED} (user status)
     */
    RefreshedSession refresh(String rawRefreshToken);

    /**
     * Runs every check of {@link #refresh(String)} without issuing tokens.
     *
     * @param token the JWT refresh token string
     * @return the user identified by the token
     * @throws com.orivo.OS.exception.AppException same codes as {@link #refresh(String)}
     */
    User validateRefreshToken(String token);

    /**
     * Legacy alias of {@link #issue(User)}.
     *
     * @param user the user to issue a token for
     * @return a signed JWT refresh token string
     * @deprecated use {@link #issue(User)}; kept so pre-US-5 callers/tests still compile.
     */
    @Deprecated(forRemoval = true)
    default String createRefreshToken(User user) {
        return issue(user);
    }

    /**
     * Result of a successful refresh.
     *
     * @param user         the token owner (already status-checked)
     * @param accessToken  the new access token
     * @param refreshToken the new refresh token (same {@code auth_time})
     */
    record RefreshedSession(User user, String accessToken, String refreshToken) {
    }
}

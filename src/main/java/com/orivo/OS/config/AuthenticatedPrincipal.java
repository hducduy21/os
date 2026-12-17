package com.orivo.OS.config;

import com.orivo.OS.entity.User;

import java.time.Instant;
import java.util.Objects;

/**
 * Result of a successful access-token authentication: the loaded user and the token expiry.
 * The expiry is kept for STOMP session re-validation (US-6).
 *
 * @param user      the user identified by the token subject
 * @param expiresAt the token {@code exp}
 * @author Claude Code
 */
public record AuthenticatedPrincipal(User user, Instant expiresAt) {

    /**
     * Validates that both components are present.
     *
     * @author Claude Code
     */
    public AuthenticatedPrincipal {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}

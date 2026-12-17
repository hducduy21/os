package com.orivo.OS.exception;

/**
 * Thrown by {@code AccessTokenAuthenticator} when a bearer token cannot authenticate a request:
 * malformed, tampered, expired, wrong {@code type} (e.g. a refresh token), or unknown subject.
 * The message is a short reason for logs only; it never contains the token or user data.
 *
 * @author Claude Code
 */
public class InvalidTokenException extends RuntimeException {

    /**
     * Creates the exception with a log-safe reason.
     *
     * @param reason short reason such as {@code "expired"} or {@code "wrong type"}
     * @author Claude Code
     */
    public InvalidTokenException(String reason) {
        super(reason);
    }
}

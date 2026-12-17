package com.orivo.OS.exception;

import lombok.Getter;

/**
 * Thrown when a request is rejected by a throttle (US-7 login brute-force protection). Mapped by
 * {@link GlobalExceptionHandler} to the error code's status (429) plus a {@code Retry-After} header.
 *
 * @author Claude Code
 */
@Getter
public class RateLimitedException extends AppException {

    private final long retryAfterSeconds;

    /**
     * Creates the exception.
     *
     * @param errorCode         the error code (e.g. {@link ErrorCode#TOO_MANY_LOGIN_ATTEMPTS})
     * @param retryAfterSeconds whole seconds until the client may retry (at least 1)
     * @author Claude Code
     */
    public RateLimitedException(ErrorCode errorCode, long retryAfterSeconds) {
        super(errorCode);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }
}

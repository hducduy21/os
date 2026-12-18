package com.orivo.OS.exception;

import lombok.Getter;

/**
 * Domain exception that carries a typed {@link ErrorCode} for structured error handling.
 *
 * @author Claude Code
 */
@Getter
public class AppException extends RuntimeException {

    private final ErrorCode errorCode;

    /**
     * Creates a new AppException from an ErrorCode.
     *
     * @param errorCode the error code describing what went wrong
     */
    public AppException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /**
     * Creates a new AppException from an ErrorCode with a more specific message (e.g. a lower size limit than the
     * code's default message names). The message is returned to the client, so it must not contain user data.
     *
     * @param errorCode the error code describing what went wrong
     * @param message   the client-facing message
     */
    public AppException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    /**
     * Creates a new AppException from an ErrorCode, keeping the underlying cause for logging.
     *
     * @param errorCode the error code describing what went wrong
     * @param cause     the underlying exception
     */
    public AppException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }
}

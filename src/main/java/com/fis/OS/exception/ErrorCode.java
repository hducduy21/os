package com.fis.OS.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Enumeration of all application-level error codes with their HTTP status mappings.
 *
 * @author Claude Code
 */
@Getter
public enum ErrorCode {

    USER_NOT_FOUND("User not found", HttpStatus.NOT_FOUND),
    EMAIL_ALREADY_EXISTS("Email is already in use", HttpStatus.CONFLICT),
    INVALID_CREDENTIALS("Invalid email or password", HttpStatus.UNAUTHORIZED),
    ACCOUNT_DISABLED("Account is disabled", HttpStatus.FORBIDDEN),
    ACCOUNT_BANNED("Account has been banned", HttpStatus.FORBIDDEN),
    INVALID_TOKEN("Invalid or expired token", HttpStatus.UNAUTHORIZED),
    REFRESH_TOKEN_NOT_FOUND("Refresh token not found", HttpStatus.UNAUTHORIZED),
    REFRESH_TOKEN_EXPIRED("Refresh token has expired, please log in again", HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED("Unauthorized access", HttpStatus.UNAUTHORIZED);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}

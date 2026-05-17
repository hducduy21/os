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
    UNAUTHORIZED("Unauthorized access", HttpStatus.UNAUTHORIZED),
    PROJECT_NOT_FOUND("Project not found", HttpStatus.NOT_FOUND),
    PROPOSAL_NOT_FOUND("Proposal not found", HttpStatus.NOT_FOUND),
    INVOICE_NOT_FOUND("Invoice not found", HttpStatus.NOT_FOUND),
    NOTIFICATION_NOT_FOUND("Notification not found", HttpStatus.NOT_FOUND),
    FORBIDDEN_ACCESS("You do not have access to this resource", HttpStatus.FORBIDDEN),
    INVALID_STAGE_TRANSITION("Invalid project stage transition", HttpStatus.BAD_REQUEST),
    PAYMENT_ALREADY_PROCESSED("This invoice has already been paid", HttpStatus.CONFLICT),
    PROJECT_REFERENCE_NOT_FOUND("Reference not found", HttpStatus.NOT_FOUND);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}

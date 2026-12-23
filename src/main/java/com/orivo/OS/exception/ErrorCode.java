package com.orivo.OS.exception;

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
    INVOICE_NOT_FOUND("Invoice not found", HttpStatus.NOT_FOUND),
    NOTIFICATION_NOT_FOUND("Notification not found", HttpStatus.NOT_FOUND),
    FORBIDDEN_ACCESS("You do not have access to this resource", HttpStatus.FORBIDDEN),
    INVALID_STAGE_TRANSITION("Invalid project stage transition", HttpStatus.BAD_REQUEST),
    PAYMENT_ALREADY_PROCESSED("This invoice has already been paid", HttpStatus.CONFLICT),
    INVOICE_CANCELLED("This invoice has been cancelled", HttpStatus.CONFLICT),
    PROJECT_REFERENCE_NOT_FOUND("Reference not found", HttpStatus.NOT_FOUND),
    FILE_UPLOAD_FAILED("Failed to upload file", HttpStatus.INTERNAL_SERVER_ERROR),
    STORAGE_OBJECT_NOT_FOUND("The requested file no longer exists", HttpStatus.NOT_FOUND),
    STORAGE_PUBLIC_URL_NOT_CONFIGURED("Public URL is not configured for this bucket", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_FILE_TYPE("Only PNG, JPG, and PDF files are allowed", HttpStatus.BAD_REQUEST),
    FILE_TOO_LARGE("File size must not exceed 20 MB", HttpStatus.BAD_REQUEST),
    INVALID_AVATAR_FILE_TYPE("Only PNG and JPG images are allowed", HttpStatus.BAD_REQUEST),
    AVATAR_TOO_LARGE("Avatar size must not exceed 5 MB", HttpStatus.BAD_REQUEST),
    AVATAR_NOT_FOUND("This user has not set an avatar", HttpStatus.NOT_FOUND),
    GOOGLE_AUTH_FAILED("Google authentication failed", HttpStatus.UNAUTHORIZED),
    INVALID_CONTRACT_TYPE("This contract type is not yet available", HttpStatus.BAD_REQUEST),
    PRIVACY_POLICY_NOT_ACCEPTED("You must accept the Personal Data Processing Policy to create an account", HttpStatus.BAD_REQUEST),
    CHANNEL_NOT_FOUND("Chat channel not found", HttpStatus.NOT_FOUND),
    NO_FILES_PROVIDED("At least one file must be provided", HttpStatus.BAD_REQUEST),
    PAYOS_REQUEST_FAILED("Failed to create PayOS payment link", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_WEBHOOK_PAYLOAD("Invalid PayOS webhook payload", HttpStatus.BAD_REQUEST),
    PRICE_ALREADY_CONFIRMED("The price has already been confirmed by the customer", HttpStatus.CONFLICT),
    PRICE_NOT_AWAITING_CONFIRMATION("There is no price estimate waiting for confirmation", HttpStatus.CONFLICT),
    INVALID_PRICE_CONFIRMATION_STATUS("Status must be CONFIRMED or RE_ESTIMATE", HttpStatus.BAD_REQUEST),
    PRICE_OUT_OF_RANGE("Price must not exceed 9999999999.99", HttpStatus.BAD_REQUEST),
    PRICE_NOT_POSITIVE("Price is required and must be greater than 0", HttpStatus.BAD_REQUEST),
    PRICE_DECIMALS_NOT_ALLOWED("A VND price must be a whole number", HttpStatus.BAD_REQUEST),
    INVALID_DEVELOPMENT_DAYS("Development days are required and must be a whole number from 1 to 3650", HttpStatus.BAD_REQUEST),
    CONTRACT_DATA_LOCKED("Contract data cannot be changed after the price has been confirmed", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_CURRENCY("Currency must be VND or USD", HttpStatus.BAD_REQUEST),
    CURRENCY_NOT_CHANGEABLE("The project currency cannot be changed", HttpStatus.BAD_REQUEST),
    PAYMENT_CURRENCY_NOT_SUPPORTED("Online payment is only available for VND invoices", HttpStatus.BAD_REQUEST),
    VALIDATION_ERROR("Request validation failed", HttpStatus.BAD_REQUEST),
    INVALID_PROJECT_SPECS("Invalid feature specifications or non-functional requirements", HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST_BODY("The request body is missing or malformed", HttpStatus.BAD_REQUEST),
    INVALID_REQUEST_PARAMETER("A request parameter has an invalid format", HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND("Resource not found", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("HTTP method not supported for this resource", HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE("Content type not supported for this resource", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    INVALID_STEP("This action is not allowed at the project's current step", HttpStatus.BAD_REQUEST),
    PROJECT_NOT_ACTIVE("The project is not active", HttpStatus.BAD_REQUEST),
    PROJECT_PAUSED("The project is paused", HttpStatus.BAD_REQUEST),
    INVALID_PROJECT_STATUS("This action is not allowed in the project's current status", HttpStatus.BAD_REQUEST),
    STATUS_NOT_CHANGEABLE("The project status cannot be changed here", HttpStatus.BAD_REQUEST),
    PROJECT_PRICE_MISSING("The project has no price", HttpStatus.BAD_REQUEST),
    NO_BALANCE_DUE("There is no remaining balance to bill", HttpStatus.BAD_REQUEST),
    BALANCE_INVOICE_EXISTS("The balance invoice has already been issued", HttpStatus.CONFLICT),
    FINAL_BALANCE_NOT_ISSUED("The balance invoice has not been issued yet", HttpStatus.BAD_REQUEST),
    PROJECT_INVOICES_NOT_PAID("All project invoices must be paid first", HttpStatus.BAD_REQUEST),
    CONTRACT_TEMPLATE_MISSING("The contract template (reports/contract.jrxml) is missing", HttpStatus.INTERNAL_SERVER_ERROR),
    CONTRACT_GENERATION_FAILED("Failed to generate the contract", HttpStatus.INTERNAL_SERVER_ERROR),
    CONTRACT_NOT_FOUND("Contract not found", HttpStatus.NOT_FOUND),
    INVALID_SIGNER_INFO("Invalid signer information", HttpStatus.BAD_REQUEST),
    INVALID_SIGN_PLACE("The place of signing is invalid or cannot be printed", HttpStatus.BAD_REQUEST),
    INVALID_SIGNATURE("The signature is invalid or the agreement was not accepted", HttpStatus.BAD_REQUEST),
    SIGNER_INFO_REQUIRED("Signer information must be submitted and the contract regenerated before signing", HttpStatus.BAD_REQUEST),
    SIGN_PLACEHOLDER_NOT_FOUND("A signing placeholder is missing in the contract PDF", HttpStatus.UNPROCESSABLE_CONTENT),
    CONTRACT_SIGNING_FAILED("Failed to apply the signature to the contract", HttpStatus.INTERNAL_SERVER_ERROR),
    IDENTITY_NOT_VERIFIED("The customer's identity has not been verified yet", HttpStatus.BAD_REQUEST),
    DOCUMENT_CHANGED("The document has changed, please reload it", HttpStatus.CONFLICT),
    DATA_CONFLICT("The request conflicts with existing data", HttpStatus.CONFLICT),
    INVALID_LEAD("The project lead must be an admin", HttpStatus.BAD_REQUEST),
    TOO_MANY_LOGIN_ATTEMPTS("Too many failed login attempts. Try again later.", HttpStatus.TOO_MANY_REQUESTS),
    CHANGE_REQUEST_NOT_FOUND("Change request not found", HttpStatus.NOT_FOUND),
    CHANGE_REQUEST_ATTACHMENT_NOT_FOUND("Change request attachment not found", HttpStatus.NOT_FOUND),
    CHANGE_REQUEST_NOT_ALLOWED("Change requests can only be created for projects in build or handover", HttpStatus.BAD_REQUEST),
    CHANGE_REQUEST_CLOSED("This change request is closed", HttpStatus.BAD_REQUEST),
    PROJECT_CANCELLED("The project has been cancelled", HttpStatus.BAD_REQUEST),
    TOO_MANY_FILES("At most 10 files can be attached", HttpStatus.BAD_REQUEST),
    INVALID_DEPOSIT("The deposit must be between 0 and the price", HttpStatus.BAD_REQUEST),
    PRICE_CHANGED("The price has changed, please review it again", HttpStatus.CONFLICT),
    APPENDIX_TEMPLATE_MISSING("The appendix template (reports/appendix.jrxml) is missing", HttpStatus.INTERNAL_SERVER_ERROR),
    APPENDIX_NOT_FOUND("Appendix not found", HttpStatus.NOT_FOUND),
    INVALID_PROGRESS_DATA("The progress file is invalid", HttpStatus.BAD_REQUEST),
    PROGRESS_NOT_FOUND("No progress data has been uploaded for this project", HttpStatus.NOT_FOUND),
    PROJECT_LEAD_NOT_FOUND("Project lead not found", HttpStatus.NOT_FOUND),
    PROJECT_LEAD_INCOMPLETE("The project lead is missing information required for sharing", HttpStatus.BAD_REQUEST),
    PROJECT_LEAD_ALREADY_CLAIMED("This project has already been activated", HttpStatus.CONFLICT),
    PROJECT_LEAD_CANCELLED("This project lead has been cancelled", HttpStatus.CONFLICT),
    PROJECT_LEAD_LINK_REQUIRED("Create a share link first", HttpStatus.CONFLICT),
    MAIL_NOT_AVAILABLE("Email sending is not available", HttpStatus.CONFLICT),
    PROJECT_INVITE_NOT_AVAILABLE("This link is not available", HttpStatus.NOT_FOUND),
    PROJECT_INVITE_EXPIRED("This link has expired", HttpStatus.GONE),
    TOO_MANY_REQUESTS("Too many requests. Try again later.", HttpStatus.TOO_MANY_REQUESTS),
    INTERNAL_ERROR("An unexpected error occurred", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}

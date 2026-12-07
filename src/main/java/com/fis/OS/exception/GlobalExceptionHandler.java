package com.fis.OS.exception;

import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.ValidationErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Centralised exception handler that maps exceptions to structured API responses. Every error body
 * carries the additive {@code code} field (the {@link ErrorCode} name, US-11); stack traces, constraint
 * names and rejected values are logged at most, never returned.
 *
 * @author Claude Code
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * Handles known application errors and returns the appropriate HTTP status.
     *
     * @param ex the thrown AppException
     * @return a structured error response
     */
    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppException(AppException ex) {
        log.error("handleAppException - {}", ex.getMessage());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage(), null));
    }

    /**
     * Maps throttle rejections (US-7) to the error code's status (429) with a {@code Retry-After}
     * header in whole seconds and the usual {@code code}. More specific than {@link #handleAppException}.
     *
     * @param ex the rate-limit exception
     * @return a 429 error response with {@code Retry-After}
     * @author Claude Code
     */
    @ExceptionHandler(RateLimitedException.class)
    public ResponseEntity<ApiResponse<Void>> handleRateLimited(RateLimitedException ex) {
        log.warn("handleRateLimited - {} retryAfter={}s", ex.getErrorCode(), ex.getRetryAfterSeconds());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage(), null));
    }

    /**
     * Maps request validation failures to 400 {@code VALIDATION_ERROR} with the per-field reasons in
     * {@code data.fieldErrors}. More specific than {@link #handleAppException}, so it takes precedence.
     *
     * @param ex the field validation exception
     * @return a 400 error response carrying the field errors
     */
    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<ApiResponse<ValidationErrorResponse>> handleFieldValidation(FieldValidationException ex) {
        log.warn("handleFieldValidation - {}", ex.getFieldErrors().keySet());
        ApiResponse<ValidationErrorResponse> body = ApiResponse.error(
                ex.getErrorCode(), ex.getMessage(), new ValidationErrorResponse(ex.getFieldErrors()));
        return ResponseEntity.status(ex.getErrorCode().getStatus()).body(body);
    }

    /**
     * Maps method-security denials ({@code @PreAuthorize}, incl. {@code AuthorizationDeniedException})
     * to 403 instead of letting them fall into the catch-all 500 (security.md S6).
     *
     * @param ex the access-denied exception
     * @return a 403 error response
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("handleAccessDenied - {}", ex.getMessage());
        return toResponse(ErrorCode.FORBIDDEN_ACCESS);
    }

    /**
     * Maps a missing or unparseable JSON body (incl. unknown enum values) to 400.
     *
     * @param ex the message-not-readable exception
     * @return a 400 error response
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException ex) {
        log.warn("handleNotReadable - {}", ex.getMessage());
        return toResponse(ErrorCode.MALFORMED_REQUEST_BODY);
    }

    /**
     * Maps a path/query parameter that cannot be converted (e.g. a malformed UUID) to 400.
     *
     * @param ex the type-mismatch exception
     * @return a 400 error response
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("handleTypeMismatch - parameter '{}': {}", ex.getName(), ex.getMessage());
        return toResponse(ErrorCode.INVALID_REQUEST_PARAMETER);
    }

    /**
     * Maps a missing required query/form parameter ({@code @RequestParam}) to 400.
     *
     * @param ex the missing-parameter exception
     * @return a 400 error response
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.warn("handleMissingParameter - parameter '{}'", ex.getParameterName());
        return toResponse(ErrorCode.INVALID_REQUEST_PARAMETER);
    }

    /**
     * Maps a database constraint violation (unique, foreign key, not-null, check) that escaped the service
     * layer to 409 {@code DATA_CONFLICT}. The constraint name is logged at warn level only and never
     * returned; the response message is generic.
     *
     * @param ex the data-integrity exception
     * @return a 409 error response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("handleDataIntegrityViolation - constraint '{}'", constraintNameOf(ex));
        return toResponse(ErrorCode.DATA_CONFLICT);
    }

    /**
     * Maps a request to an existing path with an unsupported HTTP method to 405.
     *
     * @param ex the method-not-supported exception
     * @return a 405 error response
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("handleMethodNotSupported - {}", ex.getMessage());
        return toResponse(ErrorCode.METHOD_NOT_ALLOWED);
    }

    /**
     * Maps a request to an unmapped path to 404.
     *
     * @param ex the no-resource exception
     * @return a 404 error response
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException ex) {
        log.warn("handleNoResource - {}", ex.getMessage());
        return toResponse(ErrorCode.RESOURCE_NOT_FOUND);
    }

    /**
     * Maps a multipart upload rejected by the container size limits
     * ({@code spring.servlet.multipart.max-file-size} / {@code max-request-size}) to 400
     * {@code FILE_TOO_LARGE} instead of 500 (BUG-018). Raised before the controller runs.
     *
     * @param ex the max-upload-size exception
     * @return a 400 error response
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        log.warn("handleMaxUploadSize - {}", ex.getMessage());
        return toResponse(ErrorCode.FILE_TOO_LARGE);
    }

    /**
     * Maps any other multipart parsing failure (e.g. a truncated or malformed multipart body) to 400.
     *
     * @param ex the multipart exception
     * @return a 400 error response
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMultipart(MultipartException ex) {
        log.warn("handleMultipart - {}", ex.getMessage());
        return toResponse(ErrorCode.MALFORMED_REQUEST_BODY);
    }

    /**
     * Maps a multipart request missing a required part to 400.
     *
     * @param ex the missing-part exception
     * @return a 400 error response
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingPart(MissingServletRequestPartException ex) {
        log.warn("handleMissingPart - part '{}'", ex.getRequestPartName());
        return toResponse(ErrorCode.MALFORMED_REQUEST_BODY);
    }

    /**
     * Maps a request whose Content-Type the endpoint does not consume to 415 instead of 500.
     *
     * @param ex the media-type-not-supported exception
     * @return a 415 error response
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.warn("handleMediaTypeNotSupported - {}", ex.getMessage());
        return toResponse(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    /**
     * Catch-all handler for unexpected errors: 500 {@code INTERNAL_ERROR} with a generic message; the stack
     * trace is logged, nothing about the cause is returned.
     *
     * @param ex the unhandled exception
     * @return a 500 error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(Exception ex) {
        log.error("handleGenericException - unexpected error", ex);
        return toResponse(ErrorCode.INTERNAL_ERROR);
    }

    private ResponseEntity<ApiResponse<Void>> toResponse(ErrorCode errorCode) {
        return ResponseEntity
                .status(errorCode.getStatus())
                .body(ApiResponse.error(errorCode));
    }

    /**
     * Finds the violated constraint name in the cause chain (Hibernate {@link ConstraintViolationException}),
     * for logging only.
     *
     * @param ex the data-integrity exception
     * @return the constraint name, or {@code "unknown"} if none is available
     */
    static String constraintNameOf(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                return cve.getConstraintName();
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return "unknown";
    }
}

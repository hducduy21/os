package com.fis.OS.exception;

import com.fis.OS.dto.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Centralised exception handler that maps exceptions to structured API responses.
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
                .body(ApiResponse.error(ex.getMessage()));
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
     * Catch-all handler for unexpected runtime errors.
     *
     * @param ex the unhandled exception
     * @return a 500 error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(Exception ex) {
        log.error("handleGenericException - unexpected error", ex);
        return ResponseEntity
                .internalServerError()
                .body(ApiResponse.error("An unexpected error occurred"));
    }

    private ResponseEntity<ApiResponse<Void>> toResponse(ErrorCode errorCode) {
        return ResponseEntity
                .status(errorCode.getStatus())
                .body(ApiResponse.error(errorCode.getMessage()));
    }
}

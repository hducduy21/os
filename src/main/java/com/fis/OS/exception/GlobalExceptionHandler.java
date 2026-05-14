package com.fis.OS.exception;

import com.fis.OS.dto.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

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
}

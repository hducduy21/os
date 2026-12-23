package com.orivo.OS.exception;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ChangeRequestPriceChangedData;
import com.orivo.OS.dto.response.PeriodOverlapData;
import com.orivo.OS.dto.response.PointRateChangedData;
import com.orivo.OS.dto.response.ProgressValidationErrorResponse;
import com.orivo.OS.dto.response.SignCodeInvalidData;
import com.orivo.OS.dto.response.ValidationErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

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

    /** Constraint codes that mean "missing value"; their reason replaces any other reason of the field. */
    private static final Set<String> REQUIRED_CODES = Set.of("NotBlank", "NotNull", "NotEmpty");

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
     * Maps the stale-price guard of a CR decision (US-26) to 409 {@code PRICE_CHANGED} with the current terms as
     * {@code data {price, deposit, currency}}. More specific than {@link #handleAppException}.
     *
     * @param ex the price-changed exception
     * @return a 409 error response carrying the current terms
     * @author Claude Code
     */
    @ExceptionHandler(PriceChangedException.class)
    public ResponseEntity<ApiResponse<ChangeRequestPriceChangedData>> handlePriceChanged(PriceChangedException ex) {
        log.warn("handlePriceChanged - {}", ex.getErrorCode());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage(), ex.getCurrent()));
    }

    /**
     * Maps a stale rate confirmation (US-137) to 409 {@code POINT_RATE_CHANGED} with the current rate as {@code data}.
     * More specific than {@link #handleAppException}.
     *
     * @param ex the stale-rate exception
     * @return a 409 error response carrying the current rate and currency
     */
    @ExceptionHandler(PointRateChangedException.class)
    public ResponseEntity<ApiResponse<PointRateChangedData>> handlePointRateChanged(PointRateChangedException ex) {
        log.warn("handlePointRateChanged - {}", ex.getErrorCode());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage(), ex.getCurrent()));
    }

    /**
     * Maps an overlap the admin did not accept (US-140) to 409 {@code PERIOD_OVERLAP} with the overlapping invoices as
     * {@code data}. More specific than {@link #handleAppException}.
     *
     * @param ex the overlap exception
     * @return a 409 error response carrying the invoice numbers and dates
     */
    @ExceptionHandler(PeriodOverlapException.class)
    public ResponseEntity<ApiResponse<PeriodOverlapData>> handlePeriodOverlap(PeriodOverlapException ex) {
        log.warn("handlePeriodOverlap - {} invoice(s)", ex.getOverlap().invoices().size());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage(), ex.getOverlap()));
    }

    /**
     * Maps a wrong signing code (US-119) to 400 {@code SIGN_CODE_INVALID} with {@code data.attemptsLeft}. More specific
     * than {@link #handleAppException}.
     *
     * @param ex the wrong-code exception
     * @return a 400 error response carrying the tries left
     */
    @ExceptionHandler(SignCodeInvalidException.class)
    public ResponseEntity<ApiResponse<SignCodeInvalidData>> handleSignCodeInvalid(SignCodeInvalidException ex) {
        log.warn("handleSignCodeInvalid - attemptsLeft={}", ex.getAttemptsLeft());
        return ResponseEntity
                .status(ex.getErrorCode().getStatus())
                .body(ApiResponse.error(ex.getErrorCode(), new SignCodeInvalidData(ex.getAttemptsLeft())));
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
     * Maps an invalid progress upload (US-62) to 400 {@code INVALID_PROGRESS_DATA} with {@code data.errors
     * [{path, message}]}. More specific than {@link #handleAppException}. Only the error count is logged.
     *
     * @param ex the progress validation exception
     * @return a 400 error response carrying the errors
     */
    @ExceptionHandler(ProgressValidationException.class)
    public ResponseEntity<ApiResponse<ProgressValidationErrorResponse>> handleProgressValidation(
            ProgressValidationException ex) {
        log.warn("handleProgressValidation - {} error(s)", ex.getErrors().size());
        ApiResponse<ProgressValidationErrorResponse> body = ApiResponse.error(
                ex.getErrorCode(), ex.getMessage(), new ProgressValidationErrorResponse(ex.getErrors()));
        return ResponseEntity.status(ex.getErrorCode().getStatus()).body(body);
    }

    /**
     * Maps a failed {@code @Valid} request body (Bean Validation, US-9) to 400 {@code VALIDATION_ERROR} with
     * {@code data.fieldErrors {field: reason}}: one reason per field (a required-field violation wins over the
     * others), fixed constraint messages only; rejected values are never logged or returned.
     *
     * @param ex the method-argument-not-valid exception
     * @return a 400 error response carrying the field errors
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<ValidationErrorResponse>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            putFieldError(fieldErrors, error.getField(), error);
        }
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> putFieldError(fieldErrors, error.getObjectName(), error));
        return validationErrorResponse(fieldErrors);
    }

    /**
     * Maps method-parameter validation failures ({@code HandlerMethodValidationException}, e.g. constraints on
     * a {@code @RequestParam} or a {@code @Valid} body next to constrained parameters) to 400
     * {@code VALIDATION_ERROR} with {@code data.fieldErrors}: bean fields keyed by field name, simple
     * parameters by parameter name.
     *
     * @param ex the handler-method-validation exception
     * @return a 400 error response carrying the field errors
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<ValidationErrorResponse>> handleHandlerMethodValidation(
            HandlerMethodValidationException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            if (result instanceof ParameterErrors parameterErrors) {
                for (FieldError error : parameterErrors.getFieldErrors()) {
                    putFieldError(fieldErrors, error.getField(), error);
                }
                continue;
            }
            String name = result.getMethodParameter().getParameterName();
            String key = name != null ? name : "arg" + result.getMethodParameter().getParameterIndex();
            result.getResolvableErrors().forEach(error -> putFieldError(fieldErrors, key, error));
        }
        return validationErrorResponse(fieldErrors);
    }

    /**
     * Keeps one reason per field: the first one, unless a later one is a required-field violation. List
     * element indexes are dropped from the key (US-10: {@code features[3]} is reported as {@code features}), so
     * the key is always the JSON property path the client sent.
     *
     * @param fieldErrors the field-to-reason map being built
     * @param field       the request field name (may contain list indexes)
     * @param error       the constraint violation (its default message is a fixed text)
     */
    static void putFieldError(Map<String, String> fieldErrors, String field, MessageSourceResolvable error) {
        String key = fieldKey(field);
        String message = error.getDefaultMessage() != null ? error.getDefaultMessage() : "is invalid";
        if (!fieldErrors.containsKey(key) || isRequiredViolation(error)) {
            fieldErrors.put(key, message);
        }
    }

    /**
     * Removes list/map index segments from a field path ({@code features[3]} -> {@code features},
     * {@code links.designLink} unchanged).
     *
     * @param field the field path; may be null
     * @return the path without index segments (null stays null)
     */
    static String fieldKey(String field) {
        return field == null ? null : field.replaceAll("\\[[^\\]]*]", "");
    }

    private static boolean isRequiredViolation(MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        if (codes == null || codes.length == 0) {
            return false;
        }
        return REQUIRED_CODES.contains(codes[codes.length - 1]);
    }

    private ResponseEntity<ApiResponse<ValidationErrorResponse>> validationErrorResponse(
            Map<String, String> fieldErrors) {
        log.warn("handleValidation - invalid fields {}", fieldErrors.keySet());
        ErrorCode code = ErrorCode.VALIDATION_ERROR;
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.error(code, new ValidationErrorResponse(fieldErrors)));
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
     * layer to 409 {@code DATA_CONFLICT}, or 409 {@code EMAIL_ALREADY_EXISTS} for a duplicate on a
     * {@code users.email} unique constraint (BUG-063, {@link DataConflicts#errorCodeFor}). The constraint
     * name is logged at warn level only and never returned; the response message is generic.
     *
     * @param ex the data-integrity exception
     * @return a 409 error response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("handleDataIntegrityViolation - constraint '{}'", constraintNameOf(ex));
        return toResponse(DataConflicts.errorCodeFor(ex));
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
     * Finds the violated constraint name in the cause chain, for logging only.
     *
     * @param ex the data-integrity exception
     * @return the constraint name, or {@code "unknown"} if none is available
     */
    static String constraintNameOf(DataIntegrityViolationException ex) {
        return DataConflicts.constraintNameOf(ex);
    }
}

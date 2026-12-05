package com.fis.OS.exception;

import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request validation failure ({@link ErrorCode#VALIDATION_ERROR}, 400) carrying one message per invalid
 * request field. Mapped by {@link GlobalExceptionHandler} to
 * {@code {"success":false,"message":"Request validation failed","data":{"fieldErrors":{field: message}}}}.
 *
 * @author Claude Code
 */
@Getter
public class FieldValidationException extends AppException {

    private final Map<String, String> fieldErrors;

    /**
     * Creates a validation exception for a single invalid field.
     *
     * @param field   the request field name, e.g. {@code entityUserPosition}
     * @param message the human-readable reason
     */
    public FieldValidationException(String field, String message) {
        this(Map.of(field, message));
    }

    /**
     * Creates a validation exception for several invalid fields (iteration order is kept).
     *
     * @param fieldErrors request field name to reason; must not be null
     */
    public FieldValidationException(Map<String, String> fieldErrors) {
        super(ErrorCode.VALIDATION_ERROR);
        this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
    }
}

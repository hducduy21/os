package com.orivo.OS.exception;

import com.orivo.OS.dto.response.ProgressError;
import lombok.Getter;

import java.util.List;

/**
 * An uploaded progress file failed validation (US-62). Mapped by {@link GlobalExceptionHandler} to 400
 * {@link ErrorCode#INVALID_PROGRESS_DATA} with {@code data.errors [{path, message}]}.
 *
 * @author Claude Code
 */
@Getter
public class ProgressValidationException extends AppException {

    private final List<ProgressError> errors;

    /**
     * Creates the exception.
     *
     * @param errors the validation errors (at most 100), not empty
     */
    public ProgressValidationException(List<ProgressError> errors) {
        super(ErrorCode.INVALID_PROGRESS_DATA);
        this.errors = List.copyOf(errors);
    }
}

package com.orivo.OS.dto.response;

import java.util.List;

/**
 * Payload ({@code data}) of a 400 {@code INVALID_PROGRESS_DATA} response (US-62): at most 100 errors in document
 * order.
 *
 * @param errors the validation errors
 * @author Claude Code
 */
public record ProgressValidationErrorResponse(List<ProgressError> errors) {
}

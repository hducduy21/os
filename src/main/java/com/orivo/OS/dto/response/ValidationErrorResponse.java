package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Payload ({@code data}) of a 400 {@code VALIDATION_ERROR} response: one message per invalid request field.
 *
 * @author Claude Code
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ValidationErrorResponse {

    /** Request field name (e.g. {@code entityUserPosition}) to the reason it was rejected. */
    private Map<String, String> fieldErrors;
}

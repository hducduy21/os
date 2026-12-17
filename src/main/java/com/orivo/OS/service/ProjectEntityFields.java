package com.orivo.OS.service;

import com.orivo.OS.exception.FieldValidationException;

/**
 * Normalisation and validation rules for entity fields of a project that need more than a plain copy.
 *
 * @author Claude Code
 */
public final class ProjectEntityFields {

    /** Request field name of the representative's position. */
    public static final String USER_POSITION_FIELD = "entityUserPosition";

    /** Maximum length of the position after trimming. */
    public static final int USER_POSITION_MAX_LENGTH = 255;

    private ProjectEntityFields() {
    }

    /**
     * Normalises the position of the person representing the entity (US-33): trims it, maps a blank
     * value to null and rejects values longer than {@value #USER_POSITION_MAX_LENGTH} characters.
     *
     * @param raw the value sent by the client; may be null
     * @return the trimmed position, or null when {@code raw} is null or blank
     * @throws FieldValidationException ({@code VALIDATION_ERROR}, field {@code entityUserPosition}) when too long
     */
    public static String normalizeUserPosition(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > USER_POSITION_MAX_LENGTH) {
            throw new FieldValidationException(USER_POSITION_FIELD,
                    "must be at most " + USER_POSITION_MAX_LENGTH + " characters");
        }
        return trimmed;
    }
}

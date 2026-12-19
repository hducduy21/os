package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.exception.FieldValidationException;

/**
 * Normalisation and validation rules for entity fields of a project that need more than a plain copy.
 *
 * @author Claude Code
 */
public final class ProjectEntityFields {

    /** Request field name of the representative's position. */
    public static final String USER_POSITION_FIELD = "entityUserPosition";

    /** Request field name of the entity address. */
    public static final String ADDRESS_FIELD = "entityAddress";

    /** Field error reason when the address is missing for a non-individual entity. */
    public static final String ADDRESS_REQUIRED = "is required when the entity type is not individual";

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

    /**
     * Requires an address for every entity type other than {@code individual} (bug fix 2026-12-19). No type
     * (null) and {@code individual} keep the address optional.
     *
     * @param type    the entity type; may be null
     * @param address the address; may be null
     * @throws FieldValidationException ({@code VALIDATION_ERROR}, field {@code entityAddress}) when the type is
     *                                  set, is not {@code individual} and the address is null or blank
     */
    public static void requireAddressForType(EntityType type, String address) {
        if (type != null && type != EntityType.individual && (address == null || address.isBlank())) {
            throw new FieldValidationException(ADDRESS_FIELD, ADDRESS_REQUIRED);
        }
    }

    /**
     * Returns the position to store for the given entity type: an individual has no representative position,
     * so it is dropped (null); any other type (or no type) keeps the already-normalised value.
     *
     * @param type               the entity type; may be null
     * @param normalizedPosition the position after {@link #normalizeUserPosition(String)}; may be null
     * @return null for {@code individual}, otherwise {@code normalizedPosition}
     */
    public static String positionForType(EntityType type, String normalizedPosition) {
        return type == EntityType.individual ? null : normalizedPosition;
    }

    /**
     * Maps a null or blank optional text (e.g. the now optional entity phone) to null, otherwise returns it trimmed.
     *
     * @param raw the value sent by the client; may be null
     * @return the trimmed value, or null when blank
     */
    public static String blankToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }
}

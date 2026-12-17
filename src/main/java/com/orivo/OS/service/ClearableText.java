package com.orivo.OS.service;

import java.util.Objects;

/**
 * Patch rules for optional text fields of a partial update (BUG-021, same convention as
 * {@code entityUserPosition}): null/absent keeps the stored value, a blank string ({@code ""} or whitespace)
 * clears it (stored as null), any other value is stored as sent.
 *
 * @author Claude Code
 */
public final class ClearableText {

    private ClearableText() {
    }

    /**
     * Returns the value to store after applying {@code sent} over {@code current}.
     *
     * @param sent    the request value (null = keep)
     * @param current the stored value
     * @return {@code current} when nothing was sent, null when a blank value was sent, otherwise {@code sent}
     */
    public static String apply(String sent, String current) {
        if (sent == null) {
            return current;
        }
        return blankToNull(sent);
    }

    /**
     * Tells whether {@code sent} would change the stored value. A blank stored value counts as empty, so
     * clearing an already empty field is not a change.
     *
     * @param sent   the request value (null = not sent)
     * @param stored the stored value
     * @return true when a value was sent and its stored form differs from {@code stored}
     */
    public static boolean changes(String sent, String stored) {
        return sent != null && !Objects.equals(blankToNull(sent), blankToNull(stored));
    }

    /**
     * Maps a blank string to null.
     *
     * @param value the value
     * @return null for null or blank, otherwise the value unchanged
     */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}

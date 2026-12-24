package com.orivo.OS.service;

import com.orivo.OS.dto.request.ValidationRules;

import java.util.Optional;

/**
 * Rules of the required free texts an admin writes for an action (reject, pause, cancel, identity note): not blank and
 * at most {@value #MAX} code points after normalization.
 *
 * @author Claude Code
 */
public final class ReasonText {

    /** Maximum length in code points. */
    public static final int MAX = 1000;

    private static final String TOO_LONG = "must be at most " + MAX + " characters";

    private ReasonText() {
    }

    /**
     * Normalizes line endings (CRLF/CR -> LF, BUG-091), drops NUL characters (not storable in Postgres) and trims.
     *
     * @param raw the text as sent, may be null
     * @return the normalized text, or null
     */
    public static String normalize(String raw) {
        return raw == null ? null : ChangeRequestInput.normalizeLineEndings(raw).replace("\u0000", "").strip();
    }

    /**
     * Checks a normalized text.
     *
     * @param text the result of {@link #normalize}
     * @return the field error message, or empty when the text is valid
     */
    public static Optional<String> error(String text) {
        if (text == null || text.isEmpty()) {
            return Optional.of(ValidationRules.REQUIRED);
        }
        return text.codePointCount(0, text.length()) > MAX ? Optional.of(TOO_LONG) : Optional.empty();
    }
}

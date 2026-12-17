package com.orivo.OS.entity.enums;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;
import java.util.Optional;

/**
 * Language of a user's notification emails and stored notification text (epic-5, US-50). Independent of the
 * UI language. Stored in {@code notification_preferences.email_language} as its lower-case {@link #code()}
 * through {@link com.orivo.OS.entity.converter.EmailLanguageConverter}; default {@link #VI}.
 *
 * @author Claude Code
 */
public enum EmailLanguage {
    VI("vi"),
    EN("en");

    /** Language used when none is stored or the stored value is unknown. */
    public static final EmailLanguage DEFAULT = VI;

    private final String code;

    EmailLanguage(String code) {
        this.code = code;
    }

    /**
     * Returns the wire / column value ({@code vi} or {@code en}).
     *
     * @return the lower-case language code
     * @author Claude Code
     */
    @JsonValue
    public String code() {
        return code;
    }

    /**
     * Returns the {@link Locale} used to resolve message bundles for this language.
     *
     * @return the matching locale
     * @author Claude Code
     */
    public Locale locale() {
        return Locale.forLanguageTag(code);
    }

    /**
     * Finds the language with the given code (exact, case-sensitive match).
     *
     * @param code the code, may be null
     * @return the matching language, or empty for null or an unknown code
     * @author Claude Code
     */
    public static Optional<EmailLanguage> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        for (EmailLanguage language : values()) {
            if (language.code.equals(code)) {
                return Optional.of(language);
            }
        }
        return Optional.empty();
    }
}

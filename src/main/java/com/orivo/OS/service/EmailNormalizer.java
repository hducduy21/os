package com.orivo.OS.service;

import java.util.Locale;

/**
 * Canonical form of a login email (BUG-063): emails are case-insensitive, so every write stores the
 * trimmed, lower-case ({@link Locale#ROOT}) value and every lookup compares case-insensitively.
 *
 * @author Claude Code
 */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    /**
     * Normalizes an email for storage and comparison.
     *
     * @param email the raw email (may be null)
     * @return the trimmed, lower-case email, or {@code null} if the input is null
     */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}

package com.orivo.OS.dto.request;

/**
 * Strict JSON binding of a consent flag such as {@code privacyPolicyAccepted} (US-13, BUG-081/082).
 *
 * <p>Only the JSON boolean {@code true} counts as consent. Jackson would otherwise coerce {@code "true"}
 * or {@code 1} to {@code true} (an account created without an explicit boolean) and fail a JSON
 * {@code null} on a primitive (400 {@code MALFORMED_REQUEST_BODY}). With this binding every other value
 * (absent, {@code null}, {@code false}, strings, numbers, objects) is "not accepted", so the service answers
 * 400 {@code PRIVACY_POLICY_NOT_ACCEPTED} where consent is required.
 *
 * @author Claude Code
 */
public final class ConsentFlag {

    private ConsentFlag() {
    }

    /**
     * Returns whether the raw JSON value is the boolean {@code true}.
     *
     * @param raw the raw JSON value as bound by Jackson (Boolean, String, Number, Map, List or null)
     * @return true only for {@link Boolean#TRUE}
     */
    public static boolean isAccepted(Object raw) {
        return Boolean.TRUE.equals(raw);
    }
}

package com.fis.OS.dto.request;

/**
 * Shared Bean Validation limits and messages for request DTOs (US-9, SD-epic-1 §9). Messages are fixed
 * texts and never echo the rejected value.
 *
 * @author Claude Code
 */
public final class ValidationRules {

    /** Max length of an email address. */
    public static final int EMAIL_MAX = 255;

    /** Max length of a name-like text (full name, company name, display title). */
    public static final int NAME_MAX = 255;

    /** Registration password minimum length (register only; login has no minimum). */
    public static final int PASSWORD_MIN = 8;

    /** Password maximum length (BCrypt uses at most 72 bytes). */
    public static final int PASSWORD_MAX = 72;

    /** Max length of a phone number. */
    public static final int PHONE_MAX = 20;

    /**
     * Phone pattern, same as {@code SignerInfoValidator}: 8 to 20 digits, spaces, dots or hyphens, optional
     * leading {@code +}. An empty string is accepted (optional field left empty).
     */
    public static final String PHONE_REGEX = "^$|^\\+?[0-9 .-]{8,20}$";

    /** Max length of a refresh token. */
    public static final int REFRESH_TOKEN_MAX = 4096;

    /** Max length of an OAuth authorization code or redirect URI. */
    public static final int OAUTH_VALUE_MAX = 2048;

    /** Message for a missing / blank required field. */
    public static final String REQUIRED = "is required";

    /**
     * Matches a value containing at least one non-whitespace character; used with {@code @Pattern} for optional
     * fields that must not be blank when present ({@code null} passes).
     */
    public static final String NOT_BLANK_REGEX = "(?s).*\\S.*";

    /** Message for an optional field sent as an empty or whitespace-only value. */
    public static final String NOT_BLANK = "must not be blank";

    /** Message for an invalid email address. */
    public static final String INVALID_EMAIL = "must be a valid email address";

    /** Message for an invalid phone number. */
    public static final String INVALID_PHONE =
            "must be 8 to 20 digits, spaces, dots or hyphens, optionally starting with +";

    /** Message for a registration password of the wrong length. */
    public static final String PASSWORD_LENGTH = "must be between 8 and 72 characters";

    /** Message for a password longer than {@link #PASSWORD_MAX}. */
    public static final String PASSWORD_TOO_LONG = "must be at most 72 characters";

    /** Message for a text longer than 255 characters. */
    public static final String MAX_255 = "must be at most 255 characters";

    /** Message for a phone longer than 20 characters. */
    public static final String MAX_20 = "must be at most 20 characters";

    /** Message for a text longer than 2048 characters. */
    public static final String MAX_2048 = "must be at most 2048 characters";

    /** Message for a text longer than 4096 characters. */
    public static final String MAX_4096 = "must be at most 4096 characters";

    private ValidationRules() {
    }
}

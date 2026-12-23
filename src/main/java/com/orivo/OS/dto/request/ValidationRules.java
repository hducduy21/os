package com.orivo.OS.dto.request;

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

    /**
     * Phone pattern for partial updates where a blank value clears the field (BUG-021): like
     * {@link #PHONE_REGEX} but any whitespace-only value is accepted too.
     */
    public static final String PHONE_OR_BLANK_REGEX = "^\\s*$|^\\+?[0-9 .-]{8,20}$";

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

    /**
     * Extra email rule used as {@code @Email(regexp = ...)} on top of Hibernate's syntax check: the domain must
     * contain at least one dot (a TLD), so {@code a@b} is rejected (TC-US9-006, decision 2026-12-13), the same
     * as {@code SignerInfoValidator}. An empty value is accepted (optional fields left empty / PATCH clear).
     */
    public static final String EMAIL_DOMAIN_REGEX = "^$|^[^@]+@[^@]+\\.[^@]+$";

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

    // ── Project / chat limits (US-10, SD-epic-1 §9) ──────────────────────────

    /** Max length of a project description. */
    public static final int DESCRIPTION_MAX = 10000;

    /** Max length of a postal address (entity address). */
    public static final int ADDRESS_MAX = 500;

    /** Max length of a tax id. */
    public static final int TAX_ID_MAX = 50;

    /** Max length of a timezone id. */
    public static final int TIMEZONE_MAX = 64;

    /** Max length of a URL / link. */
    public static final int URL_MAX = 2048;

    /** Max length of a long free text (style description, chat message). */
    public static final int LONG_TEXT_MAX = 5000;

    /** Max length of the expected-users text. */
    public static final int EXPECTED_USERS_MAX = 500;

    /** Max number of features on a project. */
    public static final int FEATURES_MAX_ITEMS = 50;

    /** Max length of one feature entry. */
    public static final int FEATURE_MAX = 255;

    /** Minimum budget (inclusive). */
    public static final String BUDGET_MIN = "0";

    /** Maximum budget (inclusive), the DECIMAL(12,2) range. */
    public static final String BUDGET_MAX = "9999999999.99";

    /** Integer digits allowed in a budget. */
    public static final int BUDGET_INTEGER_DIGITS = 10;

    /** Fraction digits allowed in a budget. */
    public static final int BUDGET_FRACTION_DIGITS = 2;

    /** Message for a text longer than 50 characters. */
    public static final String MAX_50 = "must be at most 50 characters";

    /** Message for a text longer than 64 characters. */
    public static final String MAX_64 = "must be at most 64 characters";

    /** Message for a text longer than 500 characters. */
    public static final String MAX_500 = "must be at most 500 characters";

    /** Message for a text longer than 5000 characters. */
    public static final String MAX_5000 = "must be at most 5000 characters";

    /** Message for a text longer than 10000 characters. */
    public static final String MAX_10000 = "must be at most 10000 characters";

    /** Message for a features list with too many items. */
    public static final String FEATURES_TOO_MANY = "must contain at most 50 items";

    /** Message for a blank feature entry. */
    public static final String FEATURE_ITEM_BLANK = "items must not be blank";

    /** Message for a feature entry longer than 255 characters. */
    public static final String FEATURE_ITEM_MAX_255 = "items must be at most 255 characters";

    /** Message for a negative budget. */
    public static final String BUDGET_NEGATIVE = "must be greater than or equal to 0";

    /** Message for a budget above the DECIMAL(12,2) range. */
    public static final String BUDGET_TOO_LARGE = "must be at most 9999999999.99";

    /** Message for a budget with more than 2 decimals (or too many integer digits). */
    public static final String BUDGET_DIGITS = "must have at most 10 integer digits and 2 decimals";

    /** Names of {@code CustomerCountry} (US-126). */
    public static final String COUNTRY_REGEX = "VIETNAM|GLOBAL";

    /** Message for an unknown country. */
    public static final String INVALID_COUNTRY = "must be one of: VIETNAM, GLOBAL";

    /** Codes of {@code EmailLanguage}. */
    public static final String LANGUAGE_REGEX = "vi|en";

    /** Message for an unknown language. */
    public static final String INVALID_LANGUAGE = "must be one of: vi, en";

    // ── SWIFT payment details (US-130, SD-epic-15 §6) ────────────────────────

    /** Max length of a bank account number or IBAN. */
    public static final int ACCOUNT_NUMBER_MAX = 64;

    /** Max length of the note shown with the bank details. */
    public static final int PAYMENT_NOTE_MAX = 1000;

    /** Upper-case BIC of 8 or 11 letters or digits; an empty value passes, so only "is required" is reported. */
    public static final String SWIFT_CODE_REGEX = "^$|^[A-Z0-9]{8}(?:[A-Z0-9]{3})?$";

    /** Message for an invalid BIC. */
    public static final String INVALID_SWIFT_CODE = "must be 8 or 11 letters or digits";

    /** Message for a text longer than 1000 characters. */
    public static final String MAX_1000 = "must be at most 1000 characters";

    private ValidationRules() {
    }
}

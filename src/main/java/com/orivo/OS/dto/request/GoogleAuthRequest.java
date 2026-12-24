package com.orivo.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Request payload sent by the frontend after completing the Google OAuth consent screen.
 * Bean Validation (US-9): {@code code} and {@code redirectUri} required, at most 2048 characters each.
 * The frontend is responsible for initiating the OAuth flow and obtaining the authorization code.
 *
 * @author Claude Code
 */
@Data
public class GoogleAuthRequest {

    /** Authorization code returned by Google to the frontend redirect URI. */
    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.OAUTH_VALUE_MAX, message = ValidationRules.MAX_2048)
    private String code;

    /** The exact redirect URI the frontend used when initiating the OAuth flow. */
    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.OAUTH_VALUE_MAX, message = ValidationRules.MAX_2048)
    private String redirectUri;

    /**
     * {@code VIETNAM} or {@code GLOBAL} (US-126). Optional, kept for older clients: when sent, it is the confirmed
     * country of the new account; when absent the user is asked after sign-in. Ignored for returning users.
     */
    @Pattern(regexp = ValidationRules.COUNTRY_REGEX, message = ValidationRules.INVALID_COUNTRY)
    private String country;

    /**
     * {@code vi} or {@code en}; sent only when the visitor chose a language, else the country decides.
     * Ignored for returning users.
     */
    @Pattern(regexp = ValidationRules.LANGUAGE_REGEX, message = ValidationRules.INVALID_LANGUAGE)
    private String language;

    /**
     * Required for first-time Google sign-ups. Must be {@code true} — the user agrees to the
     * Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP) before an account is created.
     * Absent, {@code null}, {@code false} or a non-boolean value (strict, BUG-081/082) for a new user -> 400 {@code PRIVACY_POLICY_NOT_ACCEPTED}, no account created
     * (US-13). Ignored for returning users.
     */
    private boolean privacyPolicyAccepted;

    /**
     * JSON binding of {@code privacyPolicyAccepted}: only the JSON boolean {@code true} is consent; {@code null},
     * {@code "true"}, {@code 1} or any other non-boolean value binds as {@code false} (BUG-081/082, strict boolean,
     * see {@link ConsentFlag}). Java callers use {@code setPrivacyPolicyAccepted(boolean)}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("privacyPolicyAccepted")
    public void readPrivacyPolicyAccepted(Object raw) {
        this.privacyPolicyAccepted = ConsentFlag.isAccepted(raw);
    }
}

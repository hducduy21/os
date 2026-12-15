package com.fis.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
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
     * Required for first-time Google sign-ups. Must be {@code true} — the user agrees to the
     * Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP) before an account is created.
     * Absent or {@code false} for a new user -> 400 {@code PRIVACY_POLICY_NOT_ACCEPTED}, no account created
     * (US-13). Ignored for returning users.
     */
    private boolean privacyPolicyAccepted;
}

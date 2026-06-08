package com.fis.OS.dto.request;

import lombok.Data;

/**
 * Request payload sent by the frontend after completing the Google OAuth consent screen.
 * The frontend is responsible for initiating the OAuth flow and obtaining the authorization code.
 *
 * @author Claude Code
 */
@Data
public class GoogleAuthRequest {

    /** Authorization code returned by Google to the frontend redirect URI. */
    private String code;

    /** The exact redirect URI the frontend used when initiating the OAuth flow. */
    private String redirectUri;

    /**
     * Required for first-time Google sign-ups. Must be {@code true} — the user agrees to the
     * Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP) before an account is created.
     * Ignored for returning users.
     */
    private boolean privacyPolicyAccepted;
}

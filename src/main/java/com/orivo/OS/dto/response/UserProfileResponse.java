package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Response payload containing a user's public profile information.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileResponse {

    private java.util.UUID id;
    private String email;
    private String fullName;
    private String phone;
    private String companyName;
    private String displayTitle;
    private Role role;
    private CustomerCountry country;

    /** False when the account was created through Google and must still choose its country (US-126). */
    private boolean countryConfirmed;

    /** HSL hue (0-359) for avatar colour generation. */
    private int avatarHue;

    /** Public URL of the user's uploaded avatar image, or {@code null} if none has been set. */
    private String avatarUrl;

    /** Whether the user has accepted the Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP). */
    private boolean privacyPolicyAccepted;

    /** Timestamp at which the user last accepted or withdrew consent for the policy. */
    private Instant privacyPolicyAcceptedAt;

    private Instant createdAt;

    /**
     * Signer info saved by the last successful contract regeneration (US-38), or {@code null} if none. Only
     * ever returned for the caller's own profile.
     */
    private SignerInfoResponse signerInfo;
}

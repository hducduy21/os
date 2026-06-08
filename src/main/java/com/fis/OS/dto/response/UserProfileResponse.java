package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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

    private Long id;
    private String email;
    private String fullName;
    private String phone;
    private String companyName;
    private String displayTitle;
    private Role role;

    /** HSL hue (0-359) for avatar colour generation. */
    private int avatarHue;

    /** Whether the user has accepted the Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP). */
    private boolean privacyPolicyAccepted;

    /** Timestamp at which the user last accepted or withdrew consent for the policy. */
    private LocalDateTime privacyPolicyAcceptedAt;

    private LocalDateTime createdAt;
}

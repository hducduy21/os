package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.CustomerCountry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Response returned after successful authentication or registration.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {

    private String token;
    private String tokenType;
    private String refreshToken;
    private java.util.UUID userId;
    private String email;
    private String fullName;
    private String role;
    private CustomerCountry country;

    /** False when the account was created through Google and must still choose its country (US-126). */
    private boolean countryConfirmed;
}

package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body carrying a refresh token for token rotation or logout. Bean Validation (US-9): required,
 * at most 4096 characters (refresh and logout).
 *
 * @author Claude Code
 */
@Getter
@Setter
public class RefreshTokenRequest {

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.REFRESH_TOKEN_MAX, message = ValidationRules.MAX_4096)
    private String refreshToken;
}

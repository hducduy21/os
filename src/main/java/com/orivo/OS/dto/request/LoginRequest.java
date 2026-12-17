package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body for the login endpoint. Bean Validation (US-9): email and password required, email at most
 * 255, password at most 72. No minimum password length, so existing 6-7 character passwords still log in.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class LoginRequest {

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String email;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.PASSWORD_MAX, message = ValidationRules.PASSWORD_TOO_LONG)
    private String password;
}

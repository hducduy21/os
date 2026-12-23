package com.orivo.OS.dto.response;

/**
 * {@code data} of 400 {@code SIGN_CODE_INVALID} (US-119).
 *
 * @param attemptsLeft wrong tries left; 0 = the code is void and a new one must be requested
 * @author Claude Code
 */
public record SignCodeInvalidData(int attemptsLeft) {
}

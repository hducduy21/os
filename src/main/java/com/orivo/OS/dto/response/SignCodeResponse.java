package com.orivo.OS.dto.response;

import java.time.Instant;

/**
 * A signing code was emailed (US-119). Never contains the code.
 *
 * @param maskedEmail       the masked account email, e.g. {@code n***@example.com}
 * @param expiresAt         when the code expires
 * @param resendAvailableAt when a new code may be requested
 * @author Claude Code
 */
public record SignCodeResponse(String maskedEmail, Instant expiresAt, Instant resendAvailableAt) {
}

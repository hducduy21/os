package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EmailLanguage;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A stored, not yet emailed signing code (US-119): plain values for sending after the transaction. The only place the
 * clear code exists besides the email; {@code toString} hides it and the address.
 *
 * @param otpId             the row id
 * @param code              the clear code
 * @param email             the account email
 * @param language          the user's email language
 * @param projectId         the project
 * @param projectName       the project name
 * @param expiresAt         UTC wall time
 * @param resendAvailableAt UTC wall time
 * @author Claude Code
 */
public record IssuedSignCode(UUID otpId, String code, String email, EmailLanguage language, UUID projectId,
                             String projectName, LocalDateTime expiresAt, LocalDateTime resendAvailableAt) {

    /**
     * Returns ids only.
     *
     * @return a log-safe description
     */
    @Override
    public String toString() {
        return "IssuedSignCode[otp=" + otpId + ", project=" + projectId + "]";
    }
}

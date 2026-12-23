package com.orivo.OS.dto.response;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.service.AppTime;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Record of an identity verification (US-116, CR appendix US-117). For admins only: never put it in a customer response.
 *
 * @param method         how it was verified; null when verified before US-116 (not recorded)
 * @param note           the admin's note; null when not recorded
 * @param verifiedByName full name of the verifying admin
 * @param verifiedAt     when it was verified
 * @author Claude Code
 */
public record IdentityVerificationResponse(IdentityVerificationMethod method, String note, String verifiedByName,
                                           Instant verifiedAt) {

    /**
     * Builds the record of a project contract or a CR appendix.
     *
     * @param method     stored method, may be null
     * @param note       stored note, may be null
     * @param verifier   the verifying admin, may be null
     * @param verifiedAt stored UTC time; null when not verified
     * @return the record, or null when not verified
     */
    public static IdentityVerificationResponse of(IdentityVerificationMethod method, String note, User verifier,
                                                  LocalDateTime verifiedAt) {
        if (verifiedAt == null) {
            return null;
        }
        return new IdentityVerificationResponse(method, note, verifier != null ? verifier.getFullName() : null,
                AppTime.toInstant(verifiedAt));
    }
}

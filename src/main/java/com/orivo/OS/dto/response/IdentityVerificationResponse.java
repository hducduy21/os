package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.IdentityVerificationMethod;

import java.time.Instant;

/**
 * Record of an identity verification (US-116). For admins only: never put it in a customer response.
 *
 * @param method         how it was verified; null when verified before US-116 (not recorded)
 * @param note           the admin's note; null when not recorded
 * @param verifiedByName full name of the verifying admin
 * @param verifiedAt     when it was verified
 * @author Claude Code
 */
public record IdentityVerificationResponse(IdentityVerificationMethod method, String note, String verifiedByName,
                                           Instant verifiedAt) {
}

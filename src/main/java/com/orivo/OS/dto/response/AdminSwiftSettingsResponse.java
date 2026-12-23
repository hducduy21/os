package com.orivo.OS.dto.response;

import java.time.Instant;

/**
 * SWIFT payment details for admins (US-130).
 *
 * @param configured    whether the details have been saved
 * @param details       the details, null when not configured
 * @param updatedAt     when they were last saved, null when not configured
 * @param updatedByName full name of the admin who saved them, null when not configured
 * @author Claude Code
 */
public record AdminSwiftSettingsResponse(
        boolean configured,
        SwiftDetails details,
        Instant updatedAt,
        String updatedByName) {
}

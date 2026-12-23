package com.orivo.OS.dto.response;

/**
 * SWIFT payment details for any signed-in user (US-130); never says who saved them or when.
 *
 * @param configured whether an admin has saved the details
 * @param details    the details, null when not configured
 * @author Claude Code
 */
public record SwiftSettingsResponse(boolean configured, SwiftDetails details) {
}

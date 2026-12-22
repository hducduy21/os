package com.orivo.OS.dto.response;

import java.util.UUID;

/**
 * Result of activating a shared project (US-105, SD-epic-10 §6.3).
 *
 * @param projectId the customer's project
 * @param created   true when this call created it, false when the same customer had already activated it
 * @author Claude Code
 */
public record ProjectInviteClaimResponse(UUID projectId, boolean created) {
}

package com.orivo.OS.dto.response;

import java.time.Instant;

/**
 * Why and when the project got its current status (US-124, SD-epic-13 §6). The acting admin is not exposed.
 *
 * @param reason    the admin's reason, shown to the customer; null for COMPLETED
 * @param changedAt when the status changed
 * @author Claude Code
 */
public record ProjectStatusInfoResponse(String reason, Instant changedAt) {
}

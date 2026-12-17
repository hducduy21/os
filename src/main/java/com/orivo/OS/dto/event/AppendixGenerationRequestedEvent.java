package com.orivo.OS.dto.event;

import java.util.UUID;

/**
 * Published when the owner confirms a Change Request price and the CR moves to {@code CONFIRM_CONTRACT_GENERATING}
 * (US-26, SD-epic-4-change-request §4.2). Handled after the publishing transaction commits by the appendix
 * generation listener (US-27-BE-2); a generation failure never rolls back the confirmation.
 *
 * @param changeRequestId the CR whose appendix must be generated
 * @param actorUserId     the confirming owner
 * @author Claude Code
 */
public record AppendixGenerationRequestedEvent(UUID changeRequestId, UUID actorUserId) {
}

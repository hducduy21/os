package com.orivo.OS.dto.event;

import java.util.UUID;

/**
 * Published when the customer confirms the price and the project moves to
 * {@code CONFIRM_CONTRACT_GENERATING}. Handled after the publishing transaction commits.
 *
 * @param projectId the project whose contract must be generated
 * @author Claude Code
 */
public record ContractGenerationRequestedEvent(UUID projectId) {
}

package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ProjectCompletionBlocker;

/**
 * Whether an admin can complete the project now (US-123, SD-epic-13 §3.4).
 *
 * @param ready   true when "Complete project" is allowed
 * @param blocker the first reason why not; null when ready
 * @author Claude Code
 */
public record ProjectCompletionResponse(boolean ready, ProjectCompletionBlocker blocker) {
}

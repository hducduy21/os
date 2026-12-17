package com.orivo.OS.dto.response;

/**
 * One validation error of an uploaded progress file (US-62, SD-epic-6 §5.3).
 *
 * @param path    JSON path of the invalid node, e.g. {@code sprint.tasks[3].status}; {@code $} for the whole document
 * @param message human-readable reason (never echoes the value)
 * @author Claude Code
 */
public record ProgressError(String path, String message) {
}

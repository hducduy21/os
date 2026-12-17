package com.orivo.OS.entity.progress;

/**
 * Task of a progress document, in the sprint or in the backlog (SD-epic-6 §5.1).
 *
 * @param id            task id (required, <= 64, unique across sprint and backlog)
 * @param title         title (required, <= 255)
 * @param status        {@code TODO | IN_PROGRESS | BLOCKED | DONE}
 * @param description   description (<= 5000) or null
 * @param epicId        id of an epic of the same document, or null
 * @param priority      {@code HIGH | MEDIUM | LOW} or null
 * @param points        story points 0..100, or null
 * @param assignee      assignee name (<= 255) or null
 * @param blockedReason reason when blocked (<= 1000) or null
 * @param crCode        Change Request code (e.g. {@code CR-01}) or null
 * @author Claude Code
 */
public record ProgressTask(String id, String title, String status, String description, String epicId,
                           String priority, Integer points, String assignee, String blockedReason, String crCode) {
}

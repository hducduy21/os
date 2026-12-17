package com.orivo.OS.dto.event;

import com.orivo.OS.entity.ActivityFieldChange;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Published when something happens on a project. A listener stores it as a
 * {@link com.orivo.OS.entity.ProjectActivity} asynchronously, after the publishing transaction commits.
 *
 * @param projectId  the project the action happened on
 * @param actorId    the user who performed the action
 * @param action     short human-readable description of what happened
 * @param changes    the changed fields with old and new values; empty when no project field changed
 * @param occurredAt when the action happened
 * @author Claude Code
 */
public record ProjectActivityEvent(
        UUID projectId,
        UUID actorId,
        String action,
        List<ActivityFieldChange> changes,
        LocalDateTime occurredAt) {
}

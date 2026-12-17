package com.orivo.OS.service;

import com.orivo.OS.entity.ActivityFieldChange;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;

import java.util.List;

/**
 * Records project activity. Entries are written asynchronously once the caller's transaction commits,
 * so a rolled-back action never leaves an activity behind.
 *
 * @author Claude Code
 */
public interface ProjectActivityService {

    /**
     * Records an action that did not change any tracked project field.
     *
     * @param project the project the action happened on
     * @param actor   the user who performed the action
     * @param action  short human-readable description
     */
    void record(Project project, User actor, String action);

    /**
     * Records an action together with the project fields it changed.
     *
     * @param project the project the action happened on
     * @param actor   the user who performed the action
     * @param action  short human-readable description
     * @param changes the changed fields with old and new values
     */
    void record(Project project, User actor, String action, List<ActivityFieldChange> changes);
}

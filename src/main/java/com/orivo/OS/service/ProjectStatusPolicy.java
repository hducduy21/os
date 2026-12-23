package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

/**
 * Project status rules (SD-epic-13 §3): pure and static.
 *
 * @author Claude Code
 */
public final class ProjectStatusPolicy {

    private ProjectStatusPolicy() {
    }

    /**
     * Requires an ACTIVE project.
     *
     * @param project the (locked) project
     * @throws AppException {@code PROJECT_NOT_ACTIVE} for any other status
     */
    public static void requireActive(Project project) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
    }
}

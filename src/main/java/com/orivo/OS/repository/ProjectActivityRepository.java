package com.orivo.OS.repository;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectActivity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link ProjectActivity} persistence operations.
 *
 * @author Claude Code
 */
public interface ProjectActivityRepository extends JpaRepository<ProjectActivity, UUID> {

    /**
     * Finds all activity entries for a project ordered by creation time descending (latest first).
     *
     * @param project the project
     * @return list of activities newest first
     */
    List<ProjectActivity> findByProjectOrderByCreatedAtDesc(Project project);

    /**
     * Finds the 10 most recent activity entries across all projects (admin only).
     *
     * @return up to 10 activities, newest first
     */
    List<ProjectActivity> findTop10ByOrderByCreatedAtDesc();
}

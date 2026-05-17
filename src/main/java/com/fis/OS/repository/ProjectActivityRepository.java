package com.fis.OS.repository;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.ProjectActivity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repository for {@link ProjectActivity} persistence operations.
 *
 * @author Claude Code
 */
public interface ProjectActivityRepository extends JpaRepository<ProjectActivity, Long> {

    /**
     * Finds all activity entries for a project ordered by creation time descending (latest first).
     *
     * @param project the project
     * @return list of activities newest first
     */
    List<ProjectActivity> findByProjectOrderByCreatedAtDesc(Project project);
}

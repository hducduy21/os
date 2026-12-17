package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Repository of {@link ProjectProgress} (one row per project, keyed by project id).
 *
 * @author Claude Code
 */
public interface ProjectProgressRepository extends JpaRepository<ProjectProgress, UUID> {
}

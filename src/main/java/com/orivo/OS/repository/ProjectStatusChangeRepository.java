package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Repository for the append-only {@link ProjectStatusChange} history (US-123).
 *
 * @author Claude Code
 */
public interface ProjectStatusChangeRepository extends JpaRepository<ProjectStatusChange, UUID> {
}

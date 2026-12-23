package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectStatusChange;
import com.orivo.OS.entity.enums.ProjectStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for the append-only {@link ProjectStatusChange} history (US-123).
 *
 * @author Claude Code
 */
public interface ProjectStatusChangeRepository extends JpaRepository<ProjectStatusChange, UUID> {

    /**
     * Finds the latest change of a project to the given status.
     *
     * @param projectId the project ID
     * @param toStatus  the project's current status
     * @return the change; empty when none was recorded
     */
    Optional<ProjectStatusChange> findFirstByProjectIdAndToStatusOrderByChangedAtDesc(UUID projectId,
                                                                                      ProjectStatus toStatus);
}

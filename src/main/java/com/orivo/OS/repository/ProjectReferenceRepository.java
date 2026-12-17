package com.orivo.OS.repository;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectReference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link ProjectReference} persistence operations.
 *
 * @author Claude Code
 */
public interface ProjectReferenceRepository extends JpaRepository<ProjectReference, UUID> {

    /**
     * Finds all reference attachments associated with the given project.
     *
     * @param project the project
     * @return list of references for the project
     */
    List<ProjectReference> findByProject(Project project);

    /**
     * Finds a single reference by its ID, scoped to the given project.
     *
     * @param id      the reference ID
     * @param project the owning project
     * @return the matching reference, or empty if not found or belongs to a different project
     */
    Optional<ProjectReference> findByIdAndProject(UUID id, Project project);
}

package com.fis.OS.repository;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.ProjectReference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repository for {@link ProjectReference} persistence operations.
 *
 * @author Claude Code
 */
public interface ProjectReferenceRepository extends JpaRepository<ProjectReference, Long> {

    /**
     * Finds all reference attachments associated with the given project.
     *
     * @param project the project
     * @return list of references for the project
     */
    List<ProjectReference> findByProject(Project project);
}

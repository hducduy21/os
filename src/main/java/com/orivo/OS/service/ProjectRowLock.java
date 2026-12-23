package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Takes the project row lock and reloads the project (BUG-025 rule: every write of a project row locks it first).
 * Must be called inside the caller's transaction.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ProjectRowLock {

    private final ProjectRepository projectRepository;
    private final EntityManager entityManager;

    /**
     * Locks the project row until the transaction ends and refreshes the possibly cached entity.
     *
     * @param projectId the project ID
     * @return the locked, fresh project
     * @throws AppException {@code PROJECT_NOT_FOUND} if the project does not exist
     */
    public Project lock(UUID projectId) {
        log.info("lock - start: project={}", projectId);
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        log.info("lock - end: project={}", projectId);
        return project;
    }
}

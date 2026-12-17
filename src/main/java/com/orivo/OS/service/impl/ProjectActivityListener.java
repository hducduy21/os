package com.orivo.OS.service.impl;

import com.orivo.OS.config.AsyncConfig;
import com.orivo.OS.dto.event.ProjectActivityEvent;
import com.orivo.OS.entity.ProjectActivity;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Persists {@link ProjectActivityEvent}s on the activity executor after the publishing transaction commits.
 * Events published outside a transaction are handled immediately (still asynchronously).
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ProjectActivityListener {

    private final ProjectActivityRepository projectActivityRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;

    /**
     * Saves the activity described by the event. Failures are logged and never reach the original caller.
     *
     * @param event the activity event
     */
    @Async(AsyncConfig.ACTIVITY_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onProjectActivity(ProjectActivityEvent event) {
        log.info("onProjectActivity - start");
        try {
            projectActivityRepository.save(ProjectActivity.builder()
                    .project(projectRepository.getReferenceById(event.projectId()))
                    .actor(userRepository.getReferenceById(event.actorId()))
                    .action(event.action())
                    .changes(event.changes().isEmpty() ? null : event.changes())
                    .createdAt(event.occurredAt())
                    .build());
        } catch (RuntimeException e) {
            log.error("onProjectActivity - failed to save activity '{}' for project {}",
                    event.action(), event.projectId(), e);
        }
        log.info("onProjectActivity - end");
    }
}

package com.fis.OS.service.impl;

import com.fis.OS.dto.event.ProjectActivityEvent;
import com.fis.OS.entity.ActivityFieldChange;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.service.ProjectActivityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Publishes {@link ProjectActivityEvent}s; {@link ProjectActivityListener} persists them asynchronously.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProjectActivityServiceImpl implements ProjectActivityService {

    private final ApplicationEventPublisher eventPublisher;

    /**
     * {@inheritDoc}
     */
    @Override
    public void record(Project project, User actor, String action) {
        record(project, actor, action, List.of());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void record(Project project, User actor, String action, List<ActivityFieldChange> changes) {
        log.info("record - start");
        eventPublisher.publishEvent(new ProjectActivityEvent(
                project.getId(),
                actor.getId(),
                action,
                changes != null ? List.copyOf(changes) : List.of(),
                LocalDateTime.now()));
        log.info("record - end");
    }
}

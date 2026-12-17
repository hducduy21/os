package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.dto.event.ProjectActivityEvent;
import com.orivo.OS.entity.ActivityFieldChange;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.service.ProjectActivityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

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
                AppTime.nowUtc()));
        log.info("record - end");
    }
}

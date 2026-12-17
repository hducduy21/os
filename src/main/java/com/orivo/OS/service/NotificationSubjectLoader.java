package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads the {@link NotificationSubject} of an event in its own read-only transaction: the dispatcher runs after the
 * producer's commit, where only {@code REQUIRES_NEW} work is safe (SD-epic-5 §4.1).
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationSubjectLoader {

    private final ProjectRepository projectRepository;

    /**
     * Loads the project snapshot of the event.
     *
     * @param event the event
     * @return the subject, or {@link NotificationSubject#EMPTY} when the event has no project or it is gone
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public NotificationSubject load(NotificationEvent event) {
        log.info("load - start: event={}", event.eventId());
        if (event.projectId() == null) {
            log.info("load - end: event={} has no project", event.eventId());
            return NotificationSubject.EMPTY;
        }
        Project project = projectRepository.findById(event.projectId()).orElse(null);
        if (project == null) {
            log.warn("load - end: project={} of event={} not found", event.projectId(), event.eventId());
            return NotificationSubject.EMPTY;
        }
        User customer = project.getCustomer();
        NotificationRecipient owner = customer == null ? null
                : new NotificationRecipient(customer.getId(), customer.getFullName(), customer.getStatus());
        NotificationSubject subject = new NotificationSubject(project.getId(), project.getCode(), project.getName(),
                ProjectMoney.currencyOf(project), owner);
        log.info("load - end: event={}", event.eventId());
        return subject;
    }
}

package com.orivo.OS.service;

import com.orivo.OS.dto.event.ProjectActivityEvent;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.service.impl.ProjectActivityServiceImpl;
import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests of {@link ProjectActivityServiceImpl}: the event timestamp is UTC (BUG-032).
 *
 * @author Claude Code
 */
class ProjectActivityServiceImplTest {

    @Test
    void record_publishesEventStampedInUtc() {
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        LocalDateTime before = JvmZone.utcNow();

        try (JvmZone zone = JvmZone.vietnam()) {
            new ProjectActivityServiceImpl(publisher).record(new Project(), new User(), "Did something");
        }

        ArgumentCaptor<ProjectActivityEvent> event = ArgumentCaptor.forClass(ProjectActivityEvent.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue().occurredAt()).isBetween(before, JvmZone.utcNow());
    }
}

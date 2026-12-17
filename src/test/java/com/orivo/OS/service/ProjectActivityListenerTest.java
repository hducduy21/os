package com.orivo.OS.service;

import com.orivo.OS.dto.event.ProjectActivityEvent;
import com.orivo.OS.entity.ActivityFieldChange;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectActivity;
import com.orivo.OS.entity.User;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.ProjectActivityListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectActivityListener}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectActivityListenerTest {

    @Mock
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProjectActivityListener listener;

    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 9, 29, 10, 0);

    @Test
    void onProjectActivity_savesActivityWithChangesAndEventTime() {
        Project project = Project.builder().id(PROJECT_ID).build();
        User actor = User.builder().id(ACTOR_ID).build();
        List<ActivityFieldChange> changes = List.of(new ActivityFieldChange("stage", "BUILD", "HANDOVER"));
        when(projectRepository.getReferenceById(PROJECT_ID)).thenReturn(project);
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(actor);

        listener.onProjectActivity(new ProjectActivityEvent(PROJECT_ID, ACTOR_ID, "Stage advanced", changes, OCCURRED_AT));

        verify(projectActivityRepository).save(argThat(a -> a.getProject() == project
                && a.getActor() == actor
                && a.getAction().equals("Stage advanced")
                && a.getChanges().equals(changes)
                && a.getCreatedAt().equals(OCCURRED_AT)));
    }

    @Test
    void onProjectActivity_noChanges_storesNullChanges() {
        listener.onProjectActivity(new ProjectActivityEvent(PROJECT_ID, ACTOR_ID, "Project created", List.of(), OCCURRED_AT));

        verify(projectActivityRepository).save(argThat(a -> a.getChanges() == null));
    }

    @Test
    void onProjectActivity_saveFails_doesNotThrow() {
        when(projectActivityRepository.save(any(ProjectActivity.class))).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> listener.onProjectActivity(
                new ProjectActivityEvent(PROJECT_ID, ACTOR_ID, "Project created", List.of(), OCCURRED_AT)))
                .doesNotThrowAnyException();
    }
}

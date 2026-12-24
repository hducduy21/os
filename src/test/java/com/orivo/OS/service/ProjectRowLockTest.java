package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectRowLock}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectRowLockTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private ProjectRowLock projectRowLock;

    private final UUID projectId = UUID.randomUUID();

    @Test
    void lock_reloadsTheRowWithAWriteLock() {
        Project project = Project.builder().id(projectId).build();
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));

        assertThat(projectRowLock.lock(projectId)).isSameAs(project);

        verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void lock_unknownProject_throwsNotFound() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectRowLock.lock(projectId))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(entityManager);
    }
}

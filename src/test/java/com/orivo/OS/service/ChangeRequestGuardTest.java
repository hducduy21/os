package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Guard order of {@link ChangeRequestGuard} (SD-epic-4-change-request §3).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestGuardTest {

    @Mock
    private ChangeRequestRepository repository;
    @Mock
    private EntityManager entityManager;
    @InjectMocks
    private ChangeRequestGuard guard;

    private final UUID crId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    @Test
    void lock_unknownCr_throwsNotFoundWithoutRefresh() {
        when(repository.findById(crId)).thenReturn(Optional.empty());

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.CHANGE_REQUEST_NOT_FOUND);

        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "COMPLETED"})
    void lockForOwner_activeCr_returnsLockedCr(ProjectStatus status) {
        ChangeRequest cr = stored(status, ChangeRequestStatus.ACTIVE);

        assertThat(guard.lockForOwner(crId, ownerId)).isSameAs(cr);

        InOrder order = inOrder(repository, entityManager);
        order.verify(repository).findById(crId);
        order.verify(entityManager).refresh(cr.getProject(), LockModeType.PESSIMISTIC_READ);
        order.verify(entityManager).refresh(cr, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void lockForAdmin_skipsOwnerCheck() {
        ChangeRequest cr = stored(ProjectStatus.ACTIVE, ChangeRequestStatus.ACTIVE);

        assertThat(guard.lockForAdmin(crId)).isSameAs(cr);
    }

    @Test
    void lockForOwner_notOwner_isForbiddenBeforeProjectAndStatusChecks() {
        stored(ProjectStatus.CANCELLED, ChangeRequestStatus.REJECTED);

        assertError(() -> guard.lockForOwner(crId, UUID.randomUUID()), ErrorCode.FORBIDDEN_ACCESS);
        assertError(() -> guard.lockForOwner(crId, null), ErrorCode.FORBIDDEN_ACCESS);
    }

    @Test
    void lockForOwner_projectWithoutCustomer_isForbidden() {
        ChangeRequest cr = stored(ProjectStatus.ACTIVE, ChangeRequestStatus.ACTIVE);
        cr.getProject().setCustomer(null);

        assertError(() -> guard.lockForOwner(crId, ownerId), ErrorCode.FORBIDDEN_ACCESS);
    }

    @Test
    void lock_cancelledProject_winsOverClosedCr() {
        stored(ProjectStatus.CANCELLED, ChangeRequestStatus.CANCELLED);

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.PROJECT_CANCELLED);
        assertError(() -> guard.lockForOwner(crId, ownerId), ErrorCode.PROJECT_CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(value = ChangeRequestStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void lock_closedCr_throwsClosed(ChangeRequestStatus status) {
        stored(ProjectStatus.ACTIVE, status);

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.CHANGE_REQUEST_CLOSED);
        assertError(() -> guard.lockForOwner(crId, ownerId), ErrorCode.CHANGE_REQUEST_CLOSED);
    }

    @Test
    void lock_checksTheStateReadUnderTheLock() {
        ChangeRequest cr = stored(ProjectStatus.ACTIVE, ChangeRequestStatus.ACTIVE);
        lenient().doAnswer(i -> {
            cr.setStatus(ChangeRequestStatus.CANCELLED);
            return null;
        }).when(entityManager).refresh(cr, LockModeType.PESSIMISTIC_WRITE);

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.CHANGE_REQUEST_CLOSED);
    }

    private ChangeRequest stored(ProjectStatus projectStatus, ChangeRequestStatus status) {
        User owner = User.builder().build();
        owner.setId(ownerId);
        Project project = Project.builder().customer(owner).status(projectStatus).build();
        ChangeRequest cr = ChangeRequest.builder().id(crId).project(project).status(status).build();
        when(repository.findById(crId)).thenReturn(Optional.of(cr));
        return cr;
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(ChangeRequestStatus.class)
    void lock_pausedProject_isRefusedWhateverTheCrStatus(ChangeRequestStatus status) {
        stored(ProjectStatus.PAUSED, status);

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.PROJECT_PAUSED);
        assertError(() -> guard.lockForOwner(crId, ownerId), ErrorCode.PROJECT_PAUSED);
    }

    @Test
    void lock_pauseCommittedMeanwhile_isSeenAfterTheProjectLock() {
        ChangeRequest cr = stored(ProjectStatus.ACTIVE, ChangeRequestStatus.ACTIVE);
        doAnswer(i -> {
            cr.getProject().setStatus(ProjectStatus.PAUSED);
            return null;
        }).when(entityManager).refresh(cr.getProject(), LockModeType.PESSIMISTIC_READ);

        assertError(() -> guard.lockForAdmin(crId), ErrorCode.PROJECT_PAUSED);
    }
}

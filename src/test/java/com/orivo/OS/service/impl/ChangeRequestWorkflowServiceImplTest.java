package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChangeRequestWorkflowServiceImpl} (US-25) with the real guard and state machine.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestWorkflowServiceImplTest {

    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EntityManager entityManager;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private SigningCodeTx signingCodeTx;

    private ChangeRequestWorkflowServiceImpl service;

    private final User owner = user();
    private final User admin = user();

    @BeforeEach
    void setUp() {
        service = new ChangeRequestWorkflowServiceImpl(new ChangeRequestGuard(changeRequestRepository, entityManager),
                changeRequestRepository, userRepository, new ProjectStateMachine(), activityService, eventPublisher,
                CLOCK, signingCodeTx);
    }

    @Test
    void startAnalysis_movesToConfirmEstimatingUnderLockAndRecordsActivity() {
        ChangeRequest cr = stored(ProjectStep.REQUIREMENT_ANALYSIS);
        adminExists();

        service.startAnalysis(cr.getId(), admin.getId());

        assertThat(cr.getStage()).isEqualTo(ProjectStage.CONFIRM);
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        assertThat(cr.getProject().getStage()).isEqualTo(ProjectStage.BUILD);
        verify(entityManager).refresh(cr, LockModeType.PESSIMISTIC_WRITE);
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), admin, "CR-01 analysis started");
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = "REQUIREMENT_ANALYSIS")
    void startAnalysis_otherStep_invalidAndWritesNothing(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.startAnalysis(cr.getId(), admin.getId()), ErrorCode.INVALID_STEP);

        assertThat(cr.getStep()).isEqualTo(step);
        assertNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"REQUIREMENT_ANALYSIS", "CONFIRM_PRICE_ESTIMATING"})
    void reject_beforeFirstPrice_setsRejectedAndNotifiesOwner(ProjectStep step) {
        ChangeRequest cr = stored(step);
        adminExists();

        service.reject(cr.getId(), admin.getId(), "  out of scope ");

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.REJECTED);
        assertThat(cr.getRejectionReason()).isEqualTo("out of scope");
        assertThat(cr.getRejectedBy()).isSameAs(admin);
        assertThat(cr.getRejectedAt()).isEqualTo(NOW);
        assertThat(cr.getStep()).isEqualTo(step);
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), admin, "CR-01 rejected");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.CR_REJECTED);
        assertThat(event.getValue().params().values()).doesNotContain("out of scope");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"REQUIREMENT_ANALYSIS", "CONFIRM_PRICE_ESTIMATING"})
    void reject_afterPriceSent_invalidStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.reject(cr.getId(), admin.getId(), "no"), ErrorCode.INVALID_STEP);

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.ACTIVE);
        assertNothingWritten();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void reject_blankReason_loadsAndWritesNothing(String reason) {
        assertError(() -> service.reject(UUID.randomUUID(), admin.getId(), reason), ErrorCode.VALIDATION_ERROR);

        verifyNoInteractions(changeRequestRepository, userRepository);
        assertNothingWritten();
    }

    @Test
    void normalizeReason_countsCodePointsAfterTrim() {
        String max = "😀".repeat(1000);

        assertThat(ChangeRequestWorkflowServiceImpl.normalizeReason("  " + max + "  ")).isEqualTo(max);
        assertThatThrownBy(() -> ChangeRequestWorkflowServiceImpl.normalizeReason(max + "a"))
                .isInstanceOf(FieldValidationException.class);
    }

    @Test
    void normalizeReason_crlfCountsAsOneCharacter() {
        String reason = String.join("\r\n", java.util.Collections.nCopies(500, "x")) + "y";

        assertThat(ChangeRequestWorkflowServiceImpl.normalizeReason(reason)).hasSize(1000).doesNotContain("\r");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = {"CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void withdraw_anyPreSignedStep_cancelsKeepingStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        service.withdraw(cr.getId(), owner.getId());

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.CANCELLED);
        assertThat(cr.getCancelReason()).isEqualTo("Withdrawn by customer");
        assertThat(cr.getCancelledAt()).isEqualTo(NOW);
        assertThat(cr.getStep()).isEqualTo(step);
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), owner, "CR-01 withdrawn by customer");
        verify(signingCodeTx).voidOpen(cr.getId(), SigningOtpVoidReason.CR_CLOSED);
        verifyNoInteractions(eventPublisher);

        assertError(() -> service.withdraw(cr.getId(), owner.getId()), ErrorCode.CHANGE_REQUEST_CLOSED);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void withdraw_signed_invalidStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.withdraw(cr.getId(), owner.getId()), ErrorCode.INVALID_STEP);

        assertNothingWritten();
    }

    @Test
    void withdraw_notOwner_forbidden() {
        ChangeRequest cr = stored(ProjectStep.REQUIREMENT_ANALYSIS);

        assertError(() -> service.withdraw(cr.getId(), UUID.randomUUID()), ErrorCode.FORBIDDEN_ACCESS);

        assertNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ChangeRequestStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    void everyAction_closedCr_refused(ChangeRequestStatus status) {
        ChangeRequest cr = stored(ProjectStep.REQUIREMENT_ANALYSIS);
        cr.setStatus(status);

        assertError(() -> service.startAnalysis(cr.getId(), admin.getId()), ErrorCode.CHANGE_REQUEST_CLOSED);
        assertError(() -> service.reject(cr.getId(), admin.getId(), "no"), ErrorCode.CHANGE_REQUEST_CLOSED);
        assertError(() -> service.withdraw(cr.getId(), owner.getId()), ErrorCode.CHANGE_REQUEST_CLOSED);

        assertNothingWritten();
    }

    @Test
    void everyAction_cancelledProject_refused() {
        ChangeRequest cr = stored(ProjectStep.REQUIREMENT_ANALYSIS);
        cr.getProject().setStatus(ProjectStatus.CANCELLED);

        assertError(() -> service.startAnalysis(cr.getId(), admin.getId()), ErrorCode.PROJECT_CANCELLED);
        assertError(() -> service.reject(cr.getId(), admin.getId(), "no"), ErrorCode.PROJECT_CANCELLED);
        assertError(() -> service.withdraw(cr.getId(), owner.getId()), ErrorCode.PROJECT_CANCELLED);

        assertNothingWritten();
    }

    @Test
    void unknownCr_notFound() {
        UUID id = UUID.randomUUID();
        when(changeRequestRepository.findById(id)).thenReturn(Optional.empty());

        assertError(() -> service.startAnalysis(id, admin.getId()), ErrorCode.CHANGE_REQUEST_NOT_FOUND);
    }

    @Test
    void startAnalysis_unknownOrMissingActor_unauthorized() {
        ChangeRequest first = stored(ProjectStep.REQUIREMENT_ANALYSIS);
        ChangeRequest second = stored(ProjectStep.REQUIREMENT_ANALYSIS);

        assertError(() -> service.startAnalysis(first.getId(), null), ErrorCode.UNAUTHORIZED);
        assertError(() -> service.startAnalysis(second.getId(), admin.getId()), ErrorCode.UNAUTHORIZED);

        assertNothingWritten();
    }

    private ChangeRequest stored(ProjectStep step) {
        ChangeRequest cr = changeRequest(owner, step);
        when(changeRequestRepository.findById(cr.getId())).thenReturn(Optional.of(cr));
        return cr;
    }

    private void adminExists() {
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    private void assertNothingWritten() {
        verify(changeRequestRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(activityService, eventPublisher);
    }
}

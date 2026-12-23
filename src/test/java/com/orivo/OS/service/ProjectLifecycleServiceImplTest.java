package com.orivo.OS.service;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectStatusChange;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.ProjectStatusChangeRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.ProjectLifecycleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectLifecycleServiceImpl} (US-123, US-124).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectLifecycleServiceImplTest {

    @Mock
    private ProjectRowLock projectRowLock;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectStatusChangeRepository projectStatusChangeRepository;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private Clock clock;

    @InjectMocks
    private ProjectLifecycleServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();
    private Project project;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(Instant.parse("2026-12-23T02:00:00Z"));
        project = Project.builder().id(projectId).status(ProjectStatus.ACTIVE).step(ProjectStep.HANDOVER)
                .price(new BigDecimal("3000")).build();
        lenient().when(projectRowLock.lock(projectId)).thenReturn(project);
    }

    @Test
    void complete_setsStatusWritesHistoryActivityAndOneNotification() {
        stubPaidInvoices();
        stubWrite();

        service.complete(projectId, admin.getId());

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
        assertThat(project.getStep()).isEqualTo(ProjectStep.HANDOVER);
        ArgumentCaptor<ProjectStatusChange> history = ArgumentCaptor.forClass(ProjectStatusChange.class);
        verify(projectStatusChangeRepository).save(history.capture());
        assertThat(history.getValue().getProjectId()).isEqualTo(projectId);
        assertThat(history.getValue().getFromStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(history.getValue().getToStatus()).isEqualTo(ProjectStatus.COMPLETED);
        assertThat(history.getValue().getReason()).isNull();
        assertThat(history.getValue().getChangedBy()).isEqualTo(admin.getId());
        assertThat(history.getValue().getChangedAt()).isEqualTo(LocalDateTime.of(2026, 12, 23, 2, 0));
        verify(projectActivityService).record(project, admin, "Project completed");
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        NotificationEvent notification = (NotificationEvent) event.getValue();
        assertThat(notification.types()).containsExactly(NotificationType.PROJECT_STATUS_CHANGED);
        assertThat(notification.params()).isEqualTo(Map.of("status", "COMPLETED"));
        assertThat(notification.actorUserId()).isEqualTo(admin.getId());
        InOrder order = inOrder(projectRowLock, invoiceRepository, projectRepository);
        order.verify(projectRowLock).lock(projectId);
        order.verify(invoiceRepository).findByProjectIdAndChangeRequestIsNull(projectId);
        order.verify(projectRepository).save(project);
    }

    @Test
    void complete_doubleSubmit_completesAndNotifiesOnce() {
        stubPaidInvoices();
        stubWrite();
        service.complete(projectId, admin.getId());

        assertRejected(ErrorCode.INVALID_PROJECT_STATUS);

        verify(projectRepository).save(project);
        verify(projectStatusChangeRepository).save(any(ProjectStatusChange.class));
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    @Test
    void complete_unpaidInvoice_changesNothing() {
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(projectId)).thenReturn(List.of(
                invoice(InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, "3000")));

        assertRejected(ErrorCode.PROJECT_INVOICES_NOT_PAID);

        assertNothingWritten();
    }

    @Test
    void complete_balanceNotIssued_changesNothing() {
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(projectId)).thenReturn(List.of());

        assertRejected(ErrorCode.FINAL_BALANCE_NOT_ISSUED);

        assertNothingWritten();
    }

    @Test
    void complete_unknownAdmin_changesNothing() {
        stubPaidInvoices();
        when(userRepository.findById(admin.getId())).thenReturn(Optional.empty());

        assertRejected(ErrorCode.UNAUTHORIZED);

        assertNothingWritten();
    }

    private void stubPaidInvoices() {
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(projectId)).thenReturn(List.of(
                invoice(InvoiceKind.FINAL_BALANCE, InvoiceStatus.PAID, "3000")));
    }

    private void stubWrite() {
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(projectRepository.save(project)).thenReturn(project);
    }

    private void assertRejected(ErrorCode expected) {
        assertThatThrownBy(() -> service.complete(projectId, admin.getId()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private void assertNothingWritten() {
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        verifyNoInteractions(projectRepository, projectStatusChangeRepository, projectActivityService,
                eventPublisher);
    }

    private static Invoice invoice(InvoiceKind kind, InvoiceStatus status, String amount) {
        return Invoice.builder().kind(kind).status(status).amount(new BigDecimal(amount)).build();
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE, PAUSED, Project paused", "PAUSED, ACTIVE, Project resumed"})
    void pauseAndResume_writeStatusHistoryActivityWithoutReasonAndNotification(ProjectStatus from,
            ProjectStatus to, String activity) {
        project.setStatus(from);
        project.setStep(ProjectStep.BUILD);
        stubWrite();

        reasonAction(to, "  Waiting\r\nfor assets\u0000  ");

        assertThat(project.getStatus()).isEqualTo(to);
        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
        ArgumentCaptor<ProjectStatusChange> history = ArgumentCaptor.forClass(ProjectStatusChange.class);
        verify(projectStatusChangeRepository).save(history.capture());
        assertThat(history.getValue().getFromStatus()).isEqualTo(from);
        assertThat(history.getValue().getToStatus()).isEqualTo(to);
        assertThat(history.getValue().getReason()).isEqualTo("Waiting\nfor assets");
        assertThat(history.getValue().getChangedBy()).isEqualTo(admin.getId());
        assertThat(history.getValue().getChangedAt()).isEqualTo(LocalDateTime.of(2026, 12, 23, 2, 0));
        verify(projectActivityService).record(project, admin, activity);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(((NotificationEvent) event.getValue()).params())
                .isEqualTo(Map.of("status", to.name(), "reason", "Waiting\nfor assets"));
        verifyNoInteractions(invoiceRepository);
    }

    @ParameterizedTest
    @CsvSource({"PAUSED, PAUSED", "COMPLETED, PAUSED", "CANCELLED, PAUSED", "ACTIVE, ACTIVE", "COMPLETED, ACTIVE",
            "CANCELLED, ACTIVE"})
    void pauseAndResume_wrongStatus_changesNothing(ProjectStatus from, ProjectStatus to) {
        project.setStatus(from);

        assertThatThrownBy(() -> reasonAction(to, "why"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_PROJECT_STATUS);

        assertThat(project.getStatus()).isEqualTo(from);
        verifyNoInteractions(projectRepository, projectStatusChangeRepository, projectActivityService,
                eventPublisher);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n\t", "\u0000"})
    void pauseAndResume_blankReason_isAFieldErrorBeforeTheLock(String reason) {
        assertReasonRejected(reason);
    }

    @Test
    void pauseAndResume_tooLongReason_isAFieldErrorBeforeTheLock() {
        assertReasonRejected("x".repeat(1001));
    }

    @Test
    void pause_reasonOf1000CodePointsAfterStripping_isAccepted() {
        stubWrite();
        String reason = "\uD83D\uDE00".repeat(1000);

        service.pause(projectId, admin.getId(), "  " + reason + "  ");

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.PAUSED);
    }

    private void assertReasonRejected(String reason) {
        for (ProjectStatus to : new ProjectStatus[]{ProjectStatus.PAUSED, ProjectStatus.ACTIVE}) {
            assertThatThrownBy(() -> reasonAction(to, reason))
                    .isInstanceOfSatisfying(FieldValidationException.class,
                            e -> assertThat(e.getFieldErrors()).containsOnlyKeys("reason"));
        }
        verifyNoInteractions(projectRowLock, projectRepository, projectStatusChangeRepository, eventPublisher);
    }

    private void reasonAction(ProjectStatus to, String reason) {
        if (to == ProjectStatus.PAUSED) {
            service.pause(projectId, admin.getId(), reason);
        } else {
            service.resume(projectId, admin.getId(), reason);
        }
    }
}

package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Consumer;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.CLOCK;
import static com.orivo.OS.service.impl.ChangeRequestActionFixture.NOW;
import static com.orivo.OS.service.impl.ChangeRequestActionFixture.assertError;
import static com.orivo.OS.service.impl.ChangeRequestActionFixture.changeRequest;
import static com.orivo.OS.service.impl.ChangeRequestActionFixture.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChangeRequestLifecycleServiceImpl} (US-65) with the real guard and state machine.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestLifecycleServiceImplTest {

    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private EntityManager entityManager;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceNumberAllocator allocator;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ChangeRequestLifecycleServiceImpl service;

    private final User owner = user();
    private final User admin = user();

    @BeforeEach
    void setUp() {
        service = new ChangeRequestLifecycleServiceImpl(
                new ChangeRequestGuard(changeRequestRepository, entityManager), changeRequestRepository,
                invoiceRepository, allocator, userRepository, new ProjectStateMachine(), activityService,
                eventPublisher, CLOCK);
    }

    @Test
    void advance_fromBuild_movesToHandoverAndNotifies() {
        ChangeRequest cr = stored(ProjectStep.BUILD);
        stubAdmin();

        service.advance(cr.getId(), admin.getId());

        assertThat(cr.getStep()).isEqualTo(ProjectStep.HANDOVER);
        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.ACTIVE);
        verify(activityService).record(cr.getProject(), admin, "CR-01 moved to handover");
        assertThat(published().types()).containsExactly(NotificationType.CR_HANDOVER);
        verifyNoInteractions(invoiceRepository, allocator);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "BUILD", mode = EnumSource.Mode.EXCLUDE)
    void advance_otherStep_isInvalidStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.advance(cr.getId(), admin.getId()), ErrorCode.INVALID_STEP);

        assertThat(cr.getStep()).isEqualTo(step);
        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "HANDOVER", mode = EnumSource.Mode.EXCLUDE)
    void complete_otherStep_isInvalidStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.complete(cr.getId(), admin.getId()), ErrorCode.INVALID_STEP);

        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"BUILD", "HANDOVER"}, mode = EnumSource.Mode.EXCLUDE)
    void cancel_beforeSignature_isInvalidStep(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.cancel(cr.getId(), admin.getId(), "why"), ErrorCode.INVALID_STEP);

        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ChangeRequestStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void everyAction_closedCr_isRejected(ChangeRequestStatus status) {
        ChangeRequest cr = stored(ProjectStep.HANDOVER);
        cr.setStatus(status);

        for (Consumer<ChangeRequest> action : actions()) {
            assertError(() -> action.accept(cr), ErrorCode.CHANGE_REQUEST_CLOSED);
        }

        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"REQUIREMENT_ANALYSIS", "CONFIRM_PRICE_ESTIMATING"})
    void everyAction_rejectedCrAtRejectableStep_isClosedBeforeStepCheck(ProjectStep step) {
        // BUG-095: a REJECTED CR keeps its pre-price step; the status guard must win over INVALID_STEP
        ChangeRequest cr = stored(step);
        cr.setStatus(ChangeRequestStatus.REJECTED);

        for (Consumer<ChangeRequest> action : actions()) {
            assertError(() -> action.accept(cr), ErrorCode.CHANGE_REQUEST_CLOSED);
        }

        verifyNothingWritten();
    }

    @Test
    void everyAction_cancelledProject_isRejected() {
        ChangeRequest cr = stored(ProjectStep.BUILD);
        cr.getProject().setStatus(ProjectStatus.CANCELLED);

        for (Consumer<ChangeRequest> action : actions()) {
            assertError(() -> action.accept(cr), ErrorCode.PROJECT_CANCELLED);
        }

        verifyNothingWritten();
    }

    @Test
    void everyAction_unknownCr_isNotFound() {
        ChangeRequest cr = changeRequest(owner, ProjectStep.BUILD);

        for (Consumer<ChangeRequest> action : actions()) {
            assertError(() -> action.accept(cr), ErrorCode.CHANGE_REQUEST_NOT_FOUND);
        }

        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "COMPLETED"})
    void complete_issuesOneBalanceInvoiceAndLeavesTheProjectUntouched(ProjectStatus projectStatus) {
        ChangeRequest cr = priced("1000", "300");
        Project project = cr.getProject();
        project.setStatus(projectStatus);
        project.setPrice(new BigDecimal("5000"));
        stubAdmin();
        when(allocator.next()).thenReturn("INV-2026-0009");

        service.complete(cr.getId(), admin.getId());

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.COMPLETED);
        assertThat(cr.getCompletedAt()).isEqualTo(NOW);
        assertThat(cr.getStep()).isEqualTo(ProjectStep.HANDOVER);
        ArgumentCaptor<Invoice> invoice = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(invoice.capture());
        assertThat(invoice.getValue().getInvoiceNumber()).isEqualTo("INV-2026-0009");
        assertThat(invoice.getValue().getAmount()).isEqualByComparingTo("700");
        assertThat(invoice.getValue().getKind()).isEqualTo(InvoiceKind.FINAL_BALANCE);
        assertThat(invoice.getValue().getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getValue().getDueAt()).isEqualTo(NOW.plusDays(15));
        assertThat(invoice.getValue().getChangeRequest()).isSameAs(cr);
        assertThat(invoice.getValue().getProject()).isSameAs(project);
        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
        assertThat(project.getStatus()).isEqualTo(projectStatus);
        assertThat(project.getPrice()).isEqualByComparingTo("5000");
        verify(activityService).record(project, admin, "CR-01 completed");
        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(2)).publishEvent(events.capture());
        assertThat(events.getAllValues()).map(e -> (NotificationEvent) e)
                .satisfiesExactly(
                        e -> {
                            assertThat(e.types()).containsExactly(NotificationType.INVOICE_CREATED);
                            assertThat(e.inAppOnly()).isTrue();
                        },
                        e -> assertThat(e.types()).containsExactly(NotificationType.CR_COMPLETED));
    }

    @ParameterizedTest
    @CsvSource(value = {"100;100", "0;0", "100;150", "null;null"}, delimiter = ';', nullValues = "null")
    void complete_noBalance_issuesNoInvoice(String price, String deposit) {
        ChangeRequest cr = priced(price, deposit);
        stubAdmin();

        service.complete(cr.getId(), admin.getId());

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.COMPLETED);
        verifyNoInteractions(invoiceRepository, allocator);
        assertThat(published().types()).containsExactly(NotificationType.CR_COMPLETED);
    }

    @Test
    void complete_nullDeposit_billsTheWholePriceRoundedHalfUp() {
        ChangeRequest cr = changeRequest(owner, ProjectStep.HANDOVER);
        cr.setPrice(new BigDecimal("10.005"));

        assertThat(ChangeRequestLifecycleServiceImpl.balanceOf(cr)).isEqualByComparingTo("10.01");
    }

    @Test
    void complete_balanceInvoiceAlreadyThere_createsNone() {
        ChangeRequest cr = priced("1000", "300");
        stubAdmin();
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(cr.getId(), InvoiceKind.FINAL_BALANCE))
                .thenReturn(Optional.of(Invoice.builder().build()));

        service.complete(cr.getId(), admin.getId());

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(allocator);
    }

    @Test
    void complete_doubleSubmit_isClosedAndIssuesOneInvoice() {
        ChangeRequest cr = priced("1000", "300");
        stubAdmin();

        service.complete(cr.getId(), admin.getId());
        assertError(() -> service.complete(cr.getId(), admin.getId()), ErrorCode.CHANGE_REQUEST_CLOSED);

        verify(invoiceRepository, times(1)).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"BUILD", "HANDOVER"})
    void cancel_storesTrimmedReasonAndKeepsStepAndInvoices(ProjectStep step) {
        ChangeRequest cr = stored(step);
        stubAdmin();

        service.cancel(cr.getId(), admin.getId(), "  scope dropped \r\n");

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.CANCELLED);
        assertThat(cr.getCancelReason()).isEqualTo("scope dropped");
        assertThat(cr.getCancelledAt()).isEqualTo(NOW);
        assertThat(cr.getCancelledBy()).isSameAs(admin);
        assertThat(cr.getStep()).isEqualTo(step);
        // the activity and the notification never carry the reason
        verify(activityService).record(cr.getProject(), admin, "CR-01 cancelled by Orivo");
        NotificationEvent event = published();
        assertThat(event.types()).containsExactly(NotificationType.CR_CANCELLED);
        assertThat(event.params().values()).doesNotContain("scope dropped");
        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void cancel_reasonOfExactly1000CodePoints_isAccepted() {
        ChangeRequest cr = stored(ProjectStep.BUILD);
        stubAdmin();

        service.cancel(cr.getId(), admin.getId(), "  " + "😀".repeat(1000) + "  ");

        assertThat(cr.getStatus()).isEqualTo(ChangeRequestStatus.CANCELLED);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void cancel_blankReason_isRejectedBeforeAnythingIsLoaded(String reason) {
        assertReasonRejected(reason);
    }

    @Test
    void cancel_tooLongReason_isRejected() {
        assertReasonRejected("x".repeat(1001));
    }

    @Test
    void action_unknownActor_isUnauthorized() {
        ChangeRequest cr = stored(ProjectStep.BUILD);

        assertError(() -> service.advance(cr.getId(), admin.getId()), ErrorCode.UNAUTHORIZED);
        assertError(() -> service.cancel(cr.getId(), null, "why"), ErrorCode.UNAUTHORIZED);

        verify(changeRequestRepository, never()).save(any());
    }

    private void assertReasonRejected(String reason) {
        assertThatThrownBy(() -> service.cancel(java.util.UUID.randomUUID(), admin.getId(), reason))
                .isInstanceOf(FieldValidationException.class);
        verifyNoInteractions(changeRequestRepository, activityService, eventPublisher);
    }

    private java.util.List<Consumer<ChangeRequest>> actions() {
        return java.util.List.of(
                cr -> service.advance(cr.getId(), admin.getId()),
                cr -> service.complete(cr.getId(), admin.getId()),
                cr -> service.cancel(cr.getId(), admin.getId(), "why"));
    }

    private ChangeRequest stored(ProjectStep step) {
        ChangeRequest cr = changeRequest(owner, step);
        when(changeRequestRepository.findById(cr.getId())).thenReturn(Optional.of(cr));
        return cr;
    }

    private ChangeRequest priced(String price, String deposit) {
        ChangeRequest cr = stored(ProjectStep.HANDOVER);
        cr.setPrice(price == null ? null : new BigDecimal(price));
        cr.setDeposit(deposit == null ? null : new BigDecimal(deposit));
        return cr;
    }

    private void stubAdmin() {
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    private NotificationEvent published() {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        return (NotificationEvent) event.getValue();
    }

    private void verifyNothingWritten() {
        verify(changeRequestRepository, never()).save(any());
        verifyNoInteractions(invoiceRepository, allocator, activityService, eventPublisher);
    }
}

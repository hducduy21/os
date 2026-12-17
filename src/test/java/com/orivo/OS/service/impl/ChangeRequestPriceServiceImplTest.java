package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.AppendixGenerationRequestedEvent;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.request.ChangeRequestPriceDecisionRequest;
import com.orivo.OS.dto.request.SetChangeRequestPriceRequest;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.PriceDecision;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PriceChangedException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChangeRequestPriceServiceImpl} (US-26) with the real guard and state machine.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestPriceServiceImplTest {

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

    private ChangeRequestPriceServiceImpl service;

    private final User owner = user();
    private final User admin = user();

    @BeforeEach
    void setUp() {
        service = new ChangeRequestPriceServiceImpl(new ChangeRequestGuard(changeRequestRepository, entityManager),
                changeRequestRepository, userRepository, new ProjectStateMachine(), activityService, eventPublisher,
                CLOCK);
    }

    // ---- setPrice ----

    @Test
    void setPrice_firstSend_storesTermsAndNotifies_projectUntouched() {
        ChangeRequest cr = stored(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        adminExists();

        service.setPrice(cr.getId(), admin.getId(), price("100", null));

        assertThat(cr.getPrice()).isEqualTo(new BigDecimal("100.00"));
        assertThat(cr.getDeposit()).isEqualTo(new BigDecimal("0.00"));
        assertThat(cr.getPriceSentAt()).isEqualTo(NOW);
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        Project project = cr.getProject();
        assertThat(project.getStage()).isEqualTo(ProjectStage.BUILD);
        assertThat(project.getStep()).isNull();
        assertThat(project.getPrice()).isNull();
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(project, admin, "CR-01 price sent");
        assertThat(published().params()).containsEntry("revision", "false").containsEntry("amount", "100.00");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_PRICE_RE_ESTIMATE"})
    void setPrice_changedReSend_notifiesAsRevisionKeepingFirstSentAt(ProjectStep step) {
        ChangeRequest cr = priced(step, "100", "10");
        LocalDateTime firstSent = cr.getPriceSentAt();
        adminExists();

        service.setPrice(cr.getId(), admin.getId(), price("120", "10"));

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(cr.getPrice()).isEqualByComparingTo("120");
        assertThat(cr.getPriceSentAt()).isEqualTo(firstSent);
        NotificationEvent event = published();
        assertThat(event.types()).containsExactly(NotificationType.CR_PRICE_ESTIMATED);
        assertThat(event.params()).containsEntry("revision", "true");
    }

    @Test
    void setPrice_sameTermsFromReEstimate_stillNotifies() {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE, "100", "10");
        adminExists();

        service.setPrice(cr.getId(), admin.getId(), price("100", "10"));

        verify(activityService).record(cr.getProject(), admin, "CR-01 price sent");
        published();
    }

    @Test
    void setPrice_unchangedReSendWhileWaiting_isSilent() {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "100.00", "10.00");
        adminExists();

        service.setPrice(cr.getId(), admin.getId(), price("100", "10"));

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        verifyNoInteractions(activityService, eventPublisher);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void setPrice_stepMatrix(ProjectStep step) {
        ChangeRequest cr = stored(step);
        if (ChangeRequestPriceServiceImpl.PRICE_EDITABLE_STEPS.contains(step)) {
            adminExists();
            service.setPrice(cr.getId(), admin.getId(), price("5", null));
            assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        } else {
            assertError(() -> service.setPrice(cr.getId(), admin.getId(), price("5", null)),
                    step.isPriceLocked() ? ErrorCode.PRICE_ALREADY_CONFIRMED : ErrorCode.INVALID_STEP);
            assertThat(cr.getPrice()).isNull();
            assertNothingWritten();
        }
    }

    @Test
    void setPrice_invalidTermsOrNoBody_changesNothing() {
        ChangeRequest cr = stored(ProjectStep.CONFIRM_PRICE_ESTIMATING);

        assertError(() -> service.setPrice(cr.getId(), admin.getId(), null), ErrorCode.PRICE_NOT_POSITIVE);
        assertError(() -> service.setPrice(cr.getId(), admin.getId(), price("100", "101")),
                ErrorCode.INVALID_DEPOSIT);
        assertError(() -> service.setPrice(cr.getId(), admin.getId(), price("1.5", null)),
                ErrorCode.PRICE_DECIMALS_NOT_ALLOWED);

        assertThat(cr.getPrice()).isNull();
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        assertNothingWritten();
    }

    // ---- decide ----

    @Test
    void decide_confirmed_movesToGeneratingAndRequestsAppendixOnce() {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "100.00", "10.00");

        service.decide(cr.getId(), owner.getId(), decision(PriceDecision.CONFIRMED, "100", "10"));

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(cr.getPriceConfirmedAt()).isEqualTo(NOW);
        assertThat(cr.getProject().getStage()).isEqualTo(ProjectStage.BUILD);
        assertThat(cr.getProject().getPrice()).isNull();
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), owner, "CR-01 price confirmed");
        verify(eventPublisher).publishEvent(new AppendixGenerationRequestedEvent(cr.getId(), owner.getId()));
    }

    @Test
    void decide_reEstimate_movesBackWithoutAppendix() {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "100.00", "10.00");

        service.decide(cr.getId(), owner.getId(), decision(PriceDecision.RE_ESTIMATE, "100", "10"));

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        assertThat(cr.getPriceConfirmedAt()).isNull();
        verify(activityService).record(cr.getProject(), owner, "CR-01 re-estimate requested");
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @EnumSource(PriceDecision.class)
    void decide_stalePriceOrDeposit_conflictWithCurrentTermsAndNoWrite(PriceDecision status) {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "120.00", "10.00");

        for (ChangeRequestPriceDecisionRequest stale : new ChangeRequestPriceDecisionRequest[]{
                decision(status, "100", "10"), decision(status, "120", "0")}) {
            assertThatThrownBy(() -> service.decide(cr.getId(), owner.getId(), stale))
                    .isInstanceOfSatisfying(PriceChangedException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRICE_CHANGED);
                        assertThat(e.getCurrent().price()).isEqualByComparingTo("120");
                        assertThat(e.getCurrent().deposit()).isEqualByComparingTo("10");
                        assertThat(e.getCurrent().currency()).isEqualTo(BudgetCurrency.VND);
                    });
        }

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = "CONFIRM_PRICE_WAITING_CONFIRMATION")
    void decide_wrongStep_notAwaitingConfirmation(ProjectStep step) {
        ChangeRequest cr = stored(step);

        assertError(() -> service.decide(cr.getId(), owner.getId(), decision(PriceDecision.CONFIRMED, "1", "0")),
                ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);

        assertNothingWritten();
    }

    @Test
    void decide_unknownStatusOrMissingTerms_rejectedBeforeLoading() {
        UUID id = UUID.randomUUID();
        ChangeRequestPriceDecisionRequest unknown = decision(null, "1", "0");
        unknown.setRawStatus("MAYBE");

        assertError(() -> service.decide(id, owner.getId(), unknown), ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
        assertError(() -> service.decide(id, owner.getId(), null), ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
        assertThatThrownBy(() -> service.decide(id, owner.getId(), decision(PriceDecision.CONFIRMED, null, null)))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));

        verifyNoInteractions(changeRequestRepository);
        assertNothingWritten();
    }

    @Test
    void decide_notOwner_forbidden() {
        ChangeRequest cr = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "1", "0");

        assertError(() -> service.decide(cr.getId(), UUID.randomUUID(), decision(PriceDecision.CONFIRMED, "1", "0")),
                ErrorCode.FORBIDDEN_ACCESS);

        assertNothingWritten();
    }

    @Test
    void closedCrAndCancelledProject_refusedForBothActions() {
        ChangeRequest closed = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "1", "0");
        closed.setStatus(ChangeRequestStatus.CANCELLED);
        ChangeRequest frozen = priced(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, "1", "0");
        frozen.getProject().setStatus(ProjectStatus.CANCELLED);

        assertError(() -> service.setPrice(closed.getId(), admin.getId(), price("2", null)),
                ErrorCode.CHANGE_REQUEST_CLOSED);
        assertError(() -> service.decide(closed.getId(), owner.getId(), decision(PriceDecision.CONFIRMED, "1", "0")),
                ErrorCode.CHANGE_REQUEST_CLOSED);
        assertError(() -> service.setPrice(frozen.getId(), admin.getId(), price("2", null)),
                ErrorCode.PROJECT_CANCELLED);
        assertError(() -> service.decide(frozen.getId(), owner.getId(), decision(PriceDecision.CONFIRMED, "1", "0")),
                ErrorCode.PROJECT_CANCELLED);

        assertNothingWritten();
    }

    private ChangeRequest stored(ProjectStep step) {
        ChangeRequest cr = changeRequest(owner, step);
        when(changeRequestRepository.findById(cr.getId())).thenReturn(Optional.of(cr));
        return cr;
    }

    private ChangeRequest priced(ProjectStep step, String price, String deposit) {
        ChangeRequest cr = stored(step);
        cr.setPrice(new BigDecimal(price));
        cr.setDeposit(new BigDecimal(deposit));
        cr.setPriceSentAt(NOW.minusDays(1));
        return cr;
    }

    private void adminExists() {
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    private NotificationEvent published() {
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    private void assertNothingWritten() {
        verify(changeRequestRepository, never()).save(any());
        verifyNoInteractions(activityService, eventPublisher);
    }

    private static SetChangeRequestPriceRequest price(String price, String deposit) {
        return new SetChangeRequestPriceRequest(decimal(price), decimal(deposit));
    }

    private static ChangeRequestPriceDecisionRequest decision(PriceDecision status, String price, String deposit) {
        ChangeRequestPriceDecisionRequest request = new ChangeRequestPriceDecisionRequest();
        request.setStatus(status);
        request.setPrice(decimal(price));
        request.setDeposit(decimal(deposit));
        return request;
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}

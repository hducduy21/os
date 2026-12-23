package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectRowLock;
import com.orivo.OS.service.ProjectStateMachine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link PointRateServiceImpl} (US-137).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class PointRateServiceImplTest {

    @Mock
    private ProjectRowLock projectRowLock;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;
    @Spy
    private ProjectStateMachine projectStateMachine;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private PointRateServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();
    private final User admin = User.builder().id(adminId).build();
    private Project project;

    @BeforeEach
    void setUp() {
        project = Project.builder().id(projectId).code("ORV-2026-0001").name("Shop")
                .contractType(ProjectContractType.CONTINUOUS).status(ProjectStatus.ACTIVE)
                .step(ProjectStep.CONFIRM_PRICE_ESTIMATING).budgetCurrency(BudgetCurrency.USD)
                .customer(User.builder().id(UUID.randomUUID()).build()).build();
        lenient().when(projectRowLock.lock(projectId)).thenReturn(project);
        lenient().when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        lenient().when(projectRepository.save(project)).thenReturn(project);
    }

    @Test
    void propose_firstRate_savesWaitsAndNotifiesTheOwner() {
        service.propose(projectId, adminId, new BigDecimal("2.5"));

        assertThat(project.getPointRate()).isEqualByComparingTo("2.50");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(project.getPrice()).isNull();
        assertThat(project.getDevelopmentDays()).isNull();
        verify(projectRepository).save(project);
        verify(projectActivityService).record(eq(project), eq(admin),
                argThat(t -> t.startsWith("Proposed a rate of ") && t.endsWith(" per story point")));
        NotificationEvent event = publishedEvent();
        assertThat(event.types()).containsExactly(NotificationType.POINT_RATE_PROPOSED);
        assertThat(event.params()).containsOnlyKeys("amount", "currency", "revision")
                .containsEntry("currency", "USD").containsEntry("revision", "false");
        assertThat(new BigDecimal(event.params().get("amount"))).isEqualByComparingTo("2.5");
        assertThat(event.actorUserId()).isEqualTo(adminId);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_PRICE_RE_ESTIMATE"})
    void propose_newRate_isARevision(ProjectStep step) {
        project.setStep(step);
        project.setPointRate(new BigDecimal("2.00"));

        service.propose(projectId, adminId, new BigDecimal("3"));

        assertThat(project.getPointRate()).isEqualByComparingTo("3");
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(publishedEvent().params()).containsEntry("revision", "true");
        verify(projectActivityService).record(eq(project), eq(admin), argThat(t -> t.startsWith("Revised the rate to ")));
    }

    @Test
    void propose_sameRateWhileWaiting_changesAndNotifiesNothing() {
        project.setStep(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        project.setPointRate(new BigDecimal("2.00"));

        service.propose(projectId, adminId, new BigDecimal("2"));

        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    @Test
    void propose_sameRateAfterReEstimateRequest_isSentAgain() {
        project.setStep(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        project.setPointRate(new BigDecimal("2.00"));

        service.propose(projectId, adminId, new BigDecimal("2"));

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(publishedEvent().types()).containsExactly(NotificationType.POINT_RATE_PROPOSED);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void propose_notActive_isRejected(ProjectStatus status) {
        project.setStatus(status);

        assertThatThrownBy(() -> service.propose(projectId, adminId, BigDecimal.ONE)).isInstanceOf(AppException.class);

        assertNothingChanged();
    }

    @Test
    void propose_fixedPriceProject_isWrongContractModel() {
        project.setContractType(ProjectContractType.FIXED_PRICE);

        assertRejected(BigDecimal.ONE, ErrorCode.WRONG_CONTRACT_MODEL);
    }

    @Test
    void propose_invalidRate_usesThePriceCode() {
        assertRejected(BigDecimal.ZERO, ErrorCode.PRICE_NOT_POSITIVE);
    }

    @Test
    void propose_afterConfirmation_isRefused() {
        project.setStep(ProjectStep.CONFIRM_PRICE_CONFIRMED);

        assertRejected(BigDecimal.ONE, ErrorCode.PRICE_ALREADY_CONFIRMED);
    }

    @Test
    void propose_duringRequirementAnalysis_isInvalidStep() {
        project.setStep(ProjectStep.REQUIREMENT_ANALYSIS);

        assertRejected(BigDecimal.ONE, ErrorCode.INVALID_STEP);
    }

    @Test
    void propose_unknownAdmin_isUnauthorized() {
        when(userRepository.findById(adminId)).thenReturn(Optional.empty());

        assertRejected(BigDecimal.ONE, ErrorCode.UNAUTHORIZED);
    }

    private NotificationEvent publishedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return (NotificationEvent) captor.getValue();
    }

    private void assertRejected(BigDecimal rate, ErrorCode expected) {
        assertThatThrownBy(() -> service.propose(projectId, adminId, rate))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
        assertNothingChanged();
    }

    private void assertNothingChanged() {
        assertThat(project.getPointRate()).isNull();
        verify(projectRepository, never()).save(any(Project.class));
        verifyNoInteractions(projectActivityService, eventPublisher);
    }
}

package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppendixPdfService;
import com.orivo.OS.service.AppendixTemplateDataBuilder;
import com.orivo.OS.service.ChangeRequestAppendixTx;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.service.SigningFlowUpgradeTx;
import com.orivo.OS.service.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link SigningFlowUpgradeJob} and {@link SigningFlowUpgradeTx} (US-118, SD-epic-3 §24.8).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SigningFlowUpgradeJobTest {

    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final UUID THIRD = UUID.randomUUID();

    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ChangeRequestAppendixTx appendixTx;
    @Mock
    private SigningFlowUpgradeTx upgradeTx;
    @InjectMocks
    private SigningFlowUpgradeJob job;

    @Test
    void run_oneFailingItem_neverStopsTheOthers() {
        outdated(FIRST, SECOND, THIRD);
        when(contractRepository.findProjectIdsToConfirmAgain()).thenReturn(List.of(FIRST, SECOND, THIRD));
        doThrow(new AppException(ErrorCode.CONTRACT_GENERATION_FAILED)).when(appendixTx).generateLocked(FIRST, null);
        doThrow(new IllegalStateException("boom")).when(appendixTx).generateLocked(SECOND, null);
        doThrow(new IllegalStateException("boom")).when(upgradeTx).notifyContractOwner(FIRST);

        job.run();

        verify(appendixTx).generateLocked(THIRD, null);
        verify(upgradeTx).notifyContractOwner(SECOND);
        verify(upgradeTx).notifyContractOwner(THIRD);
    }

    @Test
    void onApplicationReady_failingSelection_neverThrows() {
        when(changeRequestRepository.findIdsWithOutdatedAppendix(any()))
                .thenThrow(new IllegalStateException("database down"));

        assertThatCode(job::onApplicationReady).doesNotThrowAnyException();

        verifyNoInteractions(appendixTx, upgradeTx);
    }

    @Test
    void run_twice_regeneratesEachAppendixOnce_andRetriesOnlyTheFailedOne() {
        ChangeRequestGuard guard = mock(ChangeRequestGuard.class);
        AppendixPdfService pdfService = mock(AppendixPdfService.class);
        StorageService storageService = mock(StorageService.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        ChangeRequestAppendixTxImpl realTx = new ChangeRequestAppendixTxImpl(guard, changeRequestRepository,
                contractRepository, mock(UserRepository.class), new ProjectStateMachine(),
                mock(AppendixTemplateDataBuilder.class), pdfService, storageService,
                mock(ProjectActivityService.class), publisher, ChangeRequestActionFixture.CLOCK,
                mock(SigningCodeTx.class));
        List<ChangeRequest> crs = Stream.generate(() -> ChangeRequestActionFixture.changeRequest(
                ChangeRequestActionFixture.user(), ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN))
                .limit(2).toList();
        crs.forEach(cr -> {
            cr.setAppendixFileKey("old.pdf");
            when(guard.lockForAdmin(cr.getId())).thenReturn(cr);
        });
        // same condition as the query: only revision 0 is selected
        when(changeRequestRepository.findIdsWithOutdatedAppendix(any())).thenAnswer(call -> crs.stream()
                .filter(cr -> cr.getAppendixRevision() == 0).map(ChangeRequest::getId).toList());
        when(pdfService.render(any(), any())).thenReturn(new byte[]{1}).thenThrow(new IllegalStateException("render"))
                .thenReturn(new byte[]{1});
        SigningFlowUpgradeJob realJob = new SigningFlowUpgradeJob(changeRequestRepository, contractRepository,
                realTx, upgradeTx);

        realJob.run();
        String firstKey = crs.getFirst().getAppendixFileKey();
        assertThat(crs.get(1).getAppendixRevision()).isZero();
        realJob.run();
        realJob.run();

        assertThat(crs).extracting(ChangeRequest::getAppendixRevision).containsExactly(1, 1);
        assertThat(crs.getFirst().getAppendixFileKey()).isEqualTo(firstKey);
        verify(storageService, times(2)).putBytes(anyString(), any(), anyString());
        ArgumentCaptor<NotificationEvent> events = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(publisher, times(4)).publishEvent(events.capture());
        assertThat(events.getAllValues()).flatExtracting(NotificationEvent::types)
                .filteredOn(type -> type == NotificationType.SIGNING_PROCESS_CHANGED).hasSize(2);
    }

    @Test
    void notifyContractOwner_twice_usesTheSameDedupScopeAndWritesNothing() {
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        Project project = Project.builder().id(FIRST).step(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)
                .build();
        when(projectRepository.findById(FIRST)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(FIRST))
                .thenReturn(Optional.of(Contract.builder().contractNumber("FP-2026-0001").build()));
        SigningFlowUpgradeTx tx = new SigningFlowUpgradeTx(projectRepository, contractRepository, publisher);

        tx.notifyContractOwner(FIRST);
        tx.notifyContractOwner(FIRST);

        ArgumentCaptor<NotificationEvent> events = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(publisher, times(2)).publishEvent(events.capture());
        assertThat(events.getAllValues()).extracting(NotificationEvent::dedupScope).containsOnly(FIRST + ":0");
        assertThat(events.getValue().types()).containsExactly(NotificationType.SIGNING_PROCESS_CHANGED);
        assertThat(events.getValue().inAppOnly()).isFalse();
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        verify(projectRepository, never()).save(any());
        verify(contractRepository, never()).save(any());
    }

    @Test
    void notifyContractOwner_alreadyRegeneratedOrGone_publishesNothing() {
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        when(projectRepository.findById(FIRST)).thenReturn(Optional.of(Project.builder().id(FIRST).build()));
        when(contractRepository.findByProjectId(FIRST))
                .thenReturn(Optional.of(Contract.builder().revision(1).build()));
        when(projectRepository.findById(SECOND)).thenReturn(Optional.empty());
        SigningFlowUpgradeTx tx = new SigningFlowUpgradeTx(projectRepository, contractRepository, publisher);

        tx.notifyContractOwner(FIRST);
        tx.notifyContractOwner(SECOND);

        verifyNoInteractions(publisher);
    }

    private void outdated(UUID... ids) {
        when(changeRequestRepository.findIdsWithOutdatedAppendix(ChangeRequestAppendixTx.UNSIGNED_STEPS))
                .thenReturn(List.of(ids));
    }
}

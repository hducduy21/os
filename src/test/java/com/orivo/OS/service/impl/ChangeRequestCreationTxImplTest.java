package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestAttachmentRepository;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestCreationTx;
import com.orivo.OS.service.ChangeRequestInput;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ProjectActivityService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChangeRequestCreationTxImpl} (US-24).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestCreationTxImplTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private ChangeRequestAttachmentRepository attachmentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private EntityManager entityManager;

    private ChangeRequestCreationTxImpl tx;

    private final UUID projectId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID crId = UUID.randomUUID();
    private final ChangeRequestInput.Text text = new ChangeRequestInput.Text("Title", "Desc");
    private Project project;
    private User owner;

    @BeforeEach
    void setUp() {
        tx = new ChangeRequestCreationTxImpl(projectRepository, changeRequestRepository, attachmentRepository,
                userRepository, activityService, eventPublisher, new ChangeRequestMapper(), entityManager);
        owner = User.builder().build();
        owner.setId(ownerId);
        project = Project.builder().id(projectId).customer(owner).stage(ProjectStage.BUILD)
                .status(ProjectStatus.ACTIVE).budgetCurrency(BudgetCurrency.USD).build();
    }

    @Test
    void insert_numbersUnderTheProjectLockAndStoresANewCrWithAttachments() {
        happyPath(2);
        when(attachmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        ChangeRequestDetail detail = tx.insert(projectId, ownerId, crId, text, List.of(
                new ChangeRequestCreationTx.StoredAttachment("a.pdf", "application/pdf", "pdf", 5, "key")));

        InOrder order = inOrder(entityManager, changeRequestRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(changeRequestRepository).findMaxSeqByProjectId(projectId);
        order.verify(changeRequestRepository).saveAndFlush(any());

        ArgumentCaptor<ChangeRequest> cr = ArgumentCaptor.forClass(ChangeRequest.class);
        verify(changeRequestRepository).saveAndFlush(cr.capture());
        assertThat(cr.getValue().getId()).isEqualTo(crId);
        assertThat(cr.getValue().isNew()).isTrue();
        assertThat(cr.getValue().getSeq()).isEqualTo(3);
        assertThat(cr.getValue().getStatus()).isEqualTo(ChangeRequestStatus.ACTIVE);
        assertThat(cr.getValue().getStage()).isEqualTo(ProjectStage.REQUIREMENTS);
        assertThat(cr.getValue().getStep()).isEqualTo(ProjectStep.REQUIREMENT_ANALYSIS);
        assertThat(cr.getValue().getDeposit()).isZero();
        assertThat(cr.getValue().getPrice()).isNull();
        assertThat(cr.getValue().getCurrency()).isEqualTo(BudgetCurrency.USD);

        ArgumentCaptor<ChangeRequestAttachment> attachment = ArgumentCaptor.forClass(ChangeRequestAttachment.class);
        verify(attachmentRepository).save(attachment.capture());
        assertThat(attachment.getValue().getStorageKey()).isEqualTo("key");
        assertThat(attachment.getValue().getChangeRequest()).isSameAs(cr.getValue());

        assertThat(detail.getCode()).isEqualTo("CR-03");
        assertThat(detail.getAttachments()).hasSize(1);
        verify(activityService).record(project, owner, "CR-03 created");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.ADMIN_CR_CREATED);
        assertThat(event.getValue().actorUserId()).isEqualTo(ownerId);
    }

    @Test
    void insert_leavesTheProjectUnchanged() {
        happyPath(0);

        tx.insert(projectId, ownerId, crId, text, List.of());

        assertThat(project.getStage()).isEqualTo(ProjectStage.BUILD);
        assertThat(project.getStep()).isNull();
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(project.getBudgetCurrency()).isEqualTo(BudgetCurrency.USD);
        verifyNoInteractions(attachmentRepository);
    }

    @Test
    void insert_unknownProject_writesNothing() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertError(() -> tx.insert(projectId, ownerId, crId, text, List.of()), ErrorCode.PROJECT_NOT_FOUND);

        assertNothingWritten();
    }

    @Test
    void insert_notOwner_writesNothing() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));

        assertError(() -> tx.insert(projectId, UUID.randomUUID(), crId, text, List.of()),
                ErrorCode.FORBIDDEN_ACCESS);

        assertNothingWritten();
    }

    @Test
    void insert_projectCancelledSincePrecheck_isRejectedUnderTheLock() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        doAnswer(i -> {
            project.setStatus(ProjectStatus.CANCELLED);
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);

        assertError(() -> tx.insert(projectId, ownerId, crId, text, List.of()), ErrorCode.PROJECT_CANCELLED);

        assertNothingWritten();
    }

    @Test
    void insert_unknownActor_writesNothing() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(userRepository.findById(ownerId)).thenReturn(Optional.empty());

        assertError(() -> tx.insert(projectId, ownerId, crId, text, List.of()), ErrorCode.UNAUTHORIZED);

        assertNothingWritten();
    }

    private void happyPath(int maxSeq) {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(userRepository.findById(ownerId)).thenReturn(Optional.of(owner));
        when(changeRequestRepository.findMaxSeqByProjectId(projectId)).thenReturn(maxSeq);
        when(changeRequestRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void assertNothingWritten() {
        verifyNoInteractions(changeRequestRepository, attachmentRepository, activityService, eventPublisher);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }
}

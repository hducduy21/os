package com.fis.OS.service;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.impl.ContractServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ContractServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractServiceImplTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String KEY = "project/" + ID + "/contract/contract.pdf";
    private static final byte[] PDF = {1, 2, 3};

    @Mock
    private ProjectRepository projectRepository;
    @Spy
    private ProjectStateMachine projectStateMachine;
    @Mock
    private ContractPdfService contractPdfService;
    @Mock
    private StorageService storageService;
    @Mock
    private NotificationService notificationService;
    @InjectMocks
    private ContractServiceImpl contractService;

    private final User customer = User.builder().email("c@example.com").build();

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generate_fromGeneratableStep_uploadsStoresKeyAndNotifies(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        when(contractPdfService.render(project)).thenReturn(PDF);

        contractService.generate(ID);

        assertThat(project.getContractFileKey()).isEqualTo(KEY);
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        InOrder order = inOrder(projectRepository, contractPdfService, storageService, notificationService);
        order.verify(projectRepository).findByIdForUpdate(ID);
        order.verify(contractPdfService).render(project);
        order.verify(storageService).putBytes(KEY, PDF, "application/pdf");
        order.verify(projectRepository).save(project);
        order.verify(notificationService).createNotification(customer, "Contract ready",
                "The contract for project \"Shop\" is ready. Please review and sign it.",
                NotificationKind.GENERAL, "Shop", ID);
    }

    @Test
    void generate_unknownProject_throwsNotFound() {
        when(projectRepository.findByIdForUpdate(ID)).thenReturn(Optional.empty());

        assertError(ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(contractPdfService, storageService, notificationService);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    void generate_inactiveProject_isRejected(ProjectStatus status) {
        project(status, ProjectStep.CONFIRM_CONTRACT_GENERATING);

        assertError(ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(contractPdfService, storageService, notificationService);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generate_otherStep_isRejected(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractPdfService, storageService, notificationService);
    }

    @Test
    void generate_nullStep_isRejected() {
        project(ProjectStatus.ACTIVE, null);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractPdfService, storageService, notificationService);
    }

    @Test
    void generate_renderFails_propagatesWithoutSideEffects() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(contractPdfService.render(project)).thenThrow(new AppException(ErrorCode.CONTRACT_TEMPLATE_MISSING));

        assertError(ErrorCode.CONTRACT_TEMPLATE_MISSING);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(project.getContractFileKey()).isNull();
        verify(projectRepository, never()).save(any());
        verifyNoInteractions(storageService, notificationService);
    }

    @Test
    void generate_uploadFails_wrapsAsGenerationFailedAndKeepsStep() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        RuntimeException cause = new RuntimeException("R2 down");
        when(contractPdfService.render(project)).thenReturn(PDF);
        when(storageService.putBytes(KEY, PDF, "application/pdf")).thenThrow(cause);

        assertThatThrownBy(() -> contractService.generate(ID))
                .isInstanceOf(AppException.class)
                .hasCause(cause)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONTRACT_GENERATION_FAILED);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(project.getContractFileKey()).isNull();
        verify(projectRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    private Project project(ProjectStatus status, ProjectStep step) {
        Project project = Project.builder().id(ID).name("Shop").customer(customer)
                .status(status).step(step).build();
        when(projectRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(project));
        return project;
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> contractService.generate(ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}

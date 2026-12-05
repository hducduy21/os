package com.fis.OS.service;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.impl.ContractServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests of the {@link ContractServiceImpl} facade: precheck and call order.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractServiceImplTest {

    private static final UUID ID = UUID.randomUUID();

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ContractRecordService contractRecordService;
    @Mock
    private ContractGenerationTx contractGenerationTx;
    @InjectMocks
    private ContractServiceImpl contractService;

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generate_generatableStep_prechecksThenEnsuresRecordThenGeneratesLocked(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);
        when(contractRecordService.ensureFor(ID)).thenReturn(Contract.builder().contractNumber("FP-2026-0001").build());

        contractService.generate(ID);

        InOrder order = inOrder(projectRepository, contractRepository, contractRecordService, contractGenerationTx);
        order.verify(projectRepository).findById(ID);
        order.verify(contractRepository).findByProjectId(ID);
        order.verify(contractRecordService).ensureFor(ID);
        order.verify(contractGenerationTx).generateLocked(ID);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"NULL, false", "NULL, true", "'', true", "'  ', true"})
    void generate_legacyAwaitingSignWithoutFile_isAllowed(String fileKey, boolean hasRecord) {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        Contract contract = Contract.builder().contractNumber("FP-2026-0001").fileKey(fileKey).build();
        when(contractRepository.findByProjectId(ID))
                .thenReturn(hasRecord ? Optional.of(contract) : Optional.empty());
        when(contractRecordService.ensureFor(ID)).thenReturn(contract);

        contractService.generate(ID);

        verify(contractGenerationTx).generateLocked(ID);
    }

    @Test
    void generate_awaitingSignWithFile_isRejected() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        when(contractRepository.findByProjectId(ID))
                .thenReturn(Optional.of(Contract.builder().fileKey(StorageKeys.projectContract(ID)).build()));

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRecordService, contractGenerationTx);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = {"CONFIRM_PRICE_CONFIRMED",
            "CONFIRM_CONTRACT_GENERATING", "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN"})
    void generate_otherStep_isRejectedBeforeAnyRecord(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRecordService, contractGenerationTx);
    }

    @Test
    void generate_unknownProject_throwsNotFound() {
        assertError(ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(contractRepository, contractRecordService, contractGenerationTx);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    void generate_inactiveProject_isRejected(ProjectStatus status) {
        project(status, ProjectStep.CONFIRM_CONTRACT_GENERATING);

        assertError(ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(contractRepository, contractRecordService, contractGenerationTx);
    }

    @Test
    void generate_recordCreationFails_doesNotGenerate() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(contractRecordService.ensureFor(ID)).thenThrow(new AppException(ErrorCode.INVALID_CONTRACT_TYPE));

        assertError(ErrorCode.INVALID_CONTRACT_TYPE);

        verifyNoInteractions(contractGenerationTx);
    }

    @Test
    void facade_hasNoTransactionOfItsOwn() throws Exception {
        assertThat(ContractServiceImpl.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(ContractServiceImpl.class.getMethod("generate", UUID.class)
                .isAnnotationPresent(Transactional.class)).isFalse();
    }

    private void project(ProjectStatus status, ProjectStep step) {
        when(projectRepository.findById(ID))
                .thenReturn(Optional.of(Project.builder().id(ID).status(status).step(step).build()));
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> contractService.generate(ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}

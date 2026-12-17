package com.orivo.OS.service.impl;

import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractNumberCounterRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ContractRecordServiceImpl} with mocked repositories and transaction manager.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractRecordServiceImplTest {

    private final UUID projectId = UUID.randomUUID();

    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ContractNumberCounterRepository counterRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private TransactionStatus transactionStatus;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    }

    /** The clock is in UTC on purpose: the number year must be taken in Vietnam time by the service itself. */
    private ContractRecordServiceImpl serviceAt(String instant) {
        return new ContractRecordServiceImpl(contractRepository, counterRepository, projectRepository,
                transactionManager, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private ContractRecordServiceImpl service() {
        return serviceAt("2026-06-15T03:00:00Z");
    }

    private void givenNewProject(ProjectContractType type) {
        Project project = new Project();
        project.setContractType(type);
        when(contractRepository.findByProjectId(projectId)).thenReturn(Optional.empty());
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = "FIXED_PRICE")
    @NullSource
    void ensureFor_noRecord_allocatesFixedPriceNumberAndSaves(ProjectContractType type) {
        givenNewProject(type);
        when(counterRepository.next("FIXED_PRICE", 2026)).thenReturn(1);
        when(contractRepository.saveAndFlush(any(Contract.class))).thenAnswer(i -> i.getArgument(0));

        Contract result = service().ensureFor(projectId);

        assertThat(result.getProjectId()).isEqualTo(projectId);
        assertThat(result.getContractType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(result.getNumberYear()).isEqualTo(2026);
        assertThat(result.getNumberSeq()).isEqualTo(1);
        assertThat(result.getContractNumber()).isEqualTo("FP-2026-0001");
        assertThat(result.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 6, 15, 3, 0));
        assertThat(result.getFileKey()).isNull();
        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(definition.capture());
        assertThat(definition.getValue().getPropagationBehavior())
                .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(transactionManager).commit(transactionStatus);
        verify(projectRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void ensureFor_sequence10000_printsFiveDigits() {
        givenNewProject(null);
        when(counterRepository.next("FIXED_PRICE", 2026)).thenReturn(10000);
        when(contractRepository.saveAndFlush(any(Contract.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service().ensureFor(projectId).getContractNumber()).isEqualTo("FP-2026-10000");
    }

    @ParameterizedTest
    @CsvSource({
            // 31/12/2026 23:59:59 VN
            "2026-12-31T16:59:59Z, 2026, 2026-12-31T16:59:59",
            // 01/01/2027 00:00 VN, still 2026 in UTC
            "2026-12-31T17:00:00Z, 2027, 2026-12-31T17:00:00",
            "2026-12-31T17:30:00Z, 2027, 2026-12-31T17:30:00"
    })
    void ensureFor_yearFollowsVietnamTimeAndCreatedAtIsUtc(String instant, int year, LocalDateTime createdAt) {
        givenNewProject(ProjectContractType.FIXED_PRICE);
        when(counterRepository.next("FIXED_PRICE", year)).thenReturn(1);
        when(contractRepository.saveAndFlush(any(Contract.class))).thenAnswer(i -> i.getArgument(0));

        Contract result = serviceAt(instant).ensureFor(projectId);

        assertThat(result.getNumberYear()).isEqualTo(year);
        assertThat(result.getContractNumber()).isEqualTo("FP-" + year + "-0001");
        assertThat(result.getCreatedAt()).isEqualTo(createdAt);
        verify(counterRepository).next("FIXED_PRICE", year);
    }

    @Test
    void ensureFor_existingRecord_isReusedWithoutCallingCounter() {
        Contract existing = Contract.builder().projectId(projectId).contractNumber("FP-2025-0007").build();
        when(contractRepository.findByProjectId(projectId)).thenReturn(Optional.of(existing));

        assertThat(service().ensureFor(projectId)).isSameAs(existing);

        verifyNoInteractions(counterRepository, projectRepository);
        verify(contractRepository, never()).saveAndFlush(any());
    }

    @Test
    void ensureFor_projectMissing_throwsNotFoundAndRollsBack() {
        when(contractRepository.findByProjectId(projectId)).thenReturn(Optional.empty());
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().ensureFor(projectId))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PROJECT_NOT_FOUND));

        verifyNoInteractions(counterRepository);
        verify(transactionManager).rollback(transactionStatus);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = "FIXED_PRICE", mode = EnumSource.Mode.EXCLUDE)
    void ensureFor_unsupportedType_throwsBeforeAllocatingNumber(ProjectContractType type) {
        givenNewProject(type);

        assertThatThrownBy(() -> service().ensureFor(projectId))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CONTRACT_TYPE));

        verifyNoInteractions(counterRepository);
        verify(contractRepository, never()).saveAndFlush(any());
    }

    @Test
    void ensureFor_uniqueViolation_rollsBackAndReReadsWinnerInNewTransaction() {
        Contract winner = Contract.builder().projectId(projectId).contractNumber("FP-2026-0001").build();
        givenNewProject(null);
        when(contractRepository.findByProjectId(projectId))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(counterRepository.next("FIXED_PRICE", 2026)).thenReturn(2);
        when(contractRepository.saveAndFlush(any(Contract.class)))
                .thenThrow(new DataIntegrityViolationException("uk_contracts_project"));

        assertThat(service().ensureFor(projectId)).isSameAs(winner);

        verify(transactionManager, times(2)).getTransaction(any());
        verify(transactionManager).rollback(transactionStatus);
        verify(transactionManager).commit(transactionStatus);
        verify(counterRepository, times(1)).next("FIXED_PRICE", 2026);
    }

    @Test
    void ensureFor_violationWithoutWinnerRecord_rethrowsOriginal() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("uk_contracts_number");
        givenNewProject(null);
        when(counterRepository.next("FIXED_PRICE", 2026)).thenReturn(1);
        when(contractRepository.saveAndFlush(any(Contract.class))).thenThrow(violation);

        assertThatThrownBy(() -> service().ensureFor(projectId)).isSameAs(violation);
    }
}

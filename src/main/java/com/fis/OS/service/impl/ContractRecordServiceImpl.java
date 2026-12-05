package com.fis.OS.service.impl;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.enums.ProjectContractType;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractNumberCounterRepository;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ContractNumbering;
import com.fis.OS.service.ContractRecordService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

/**
 * Default {@link ContractRecordService}. Each attempt runs in its own {@code REQUIRES_NEW} transaction
 * (programmatic, so the unique-violation fallback can re-read in a fresh transaction after the failed one
 * rolled back).
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class ContractRecordServiceImpl implements ContractRecordService {

    /** Contract numbers and dates use Vietnam time. */
    static final ZoneId CONTRACT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ContractRepository contractRepository;
    private final ContractNumberCounterRepository counterRepository;
    private final ProjectRepository projectRepository;
    private final TransactionTemplate requiresNewTx;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param contractRepository contract records
     * @param counterRepository  number counters
     * @param projectRepository  projects (read only, no lock)
     * @param transactionManager transaction manager used for the {@code REQUIRES_NEW} transactions
     * @param clock              application clock (number year, timestamps)
     */
    public ContractRecordServiceImpl(ContractRepository contractRepository,
                                     ContractNumberCounterRepository counterRepository,
                                     ProjectRepository projectRepository,
                                     PlatformTransactionManager transactionManager,
                                     Clock clock) {
        this.contractRepository = contractRepository;
        this.counterRepository = counterRepository;
        this.projectRepository = projectRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Contract ensureFor(UUID projectId) {
        log.info("ensureFor - start: project={}", projectId);
        Contract contract;
        try {
            contract = requiresNewTx.execute(status -> findOrCreate(projectId));
        } catch (DataIntegrityViolationException e) {
            log.warn("ensureFor - insert lost a race for project={}, re-reading the winner's record: {}",
                    projectId, e.getMostSpecificCause().getMessage());
            contract = requiresNewTx.execute(status -> contractRepository.findByProjectId(projectId).orElse(null));
            if (contract == null) {
                throw e;
            }
        }
        log.info("ensureFor - end: project={} number={}", projectId, contract.getContractNumber());
        return contract;
    }

    /**
     * Returns the existing record or allocates a number and inserts a new one (flushed, so a unique
     * violation surfaces inside the transaction).
     *
     * @param projectId the project ID
     * @return the record
     */
    private Contract findOrCreate(UUID projectId) {
        Optional<Contract> existing = contractRepository.findByProjectId(projectId);
        if (existing.isPresent()) {
            return existing.get();
        }
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        ProjectContractType type = ContractNumbering.resolveType(project.getContractType());
        LocalDateTime now = LocalDateTime.now(clock.withZone(CONTRACT_ZONE));
        int year = LocalDate.now(clock.withZone(CONTRACT_ZONE)).getYear();
        int seq = counterRepository.next(type.name(), year);
        Contract contract = Contract.builder()
                .projectId(projectId)
                .contractType(type)
                .numberYear(year)
                .numberSeq(seq)
                .contractNumber(ContractNumbering.format(type, year, seq))
                .createdAt(now)
                .build();
        Contract saved = contractRepository.saveAndFlush(contract);
        log.info("findOrCreate - created contract {} for project={}", saved.getContractNumber(), projectId);
        return saved;
    }
}

package com.fis.OS.service.impl;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ContractGenerationTx;
import com.fis.OS.service.ContractRecordService;
import com.fis.OS.service.ContractService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Default {@link ContractService}: a facade without its own transaction (SD-epic-3 §5.1, §12). It runs a
 * read-only precheck, ensures the contract record (own short transaction, before any project lock) and then
 * delegates to {@link ContractGenerationTx#generateLocked(UUID)} (own locked transaction).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractServiceImpl implements ContractService {

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ContractRecordService contractRecordService;
    private final ContractGenerationTx contractGenerationTx;

    /**
     * {@inheritDoc}
     */
    @Override
    public void generate(UUID projectId) {
        log.info("generate - start: project={}", projectId);
        precheck(projectId);
        Contract contract = contractRecordService.ensureFor(projectId);
        log.info("generate - record {} for project={}", contract.getContractNumber(), projectId);
        contractGenerationTx.generateLocked(projectId);
        log.info("generate - end: project={}", projectId);
    }

    /**
     * Read-only guard before any record is created: project exists, is ACTIVE and its step allows
     * generation (incl. the legacy case of SD-epic-3 §9.3). Re-checked under the lock in
     * {@link ContractGenerationTx#generateLocked(UUID)}.
     *
     * @param projectId the project ID
     */
    private void precheck(UUID projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        boolean recordHasFile = contractRepository.findByProjectId(projectId)
                .map(c -> c.getFileKey() != null && !c.getFileKey().isBlank())
                .orElse(false);
        if (!ContractGenerationTx.isGeneratable(project.getStep(), recordHasFile)) {
            log.warn("precheck - rejected project={} step={} recordHasFile={}",
                    projectId, project.getStep(), recordHasFile);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
    }
}

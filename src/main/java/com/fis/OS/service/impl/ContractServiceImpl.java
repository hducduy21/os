package com.fis.OS.service.impl;

import com.fis.OS.dto.request.CustomerSignRequest;
import com.fis.OS.dto.request.FisSignRequest;
import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.SignerInfo;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ContractGenerationTx;
import com.fis.OS.service.ContractRecordService;
import com.fis.OS.service.ContractService;
import com.fis.OS.service.ContractSigningTx;
import com.fis.OS.service.CustomerSignValidator;
import com.fis.OS.service.CustomerSignValidator.ValidatedSign;
import com.fis.OS.service.SignatureImageValidator;
import com.fis.OS.service.StorageService;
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
    private final StorageService storageService;
    private final CustomerSignValidator customerSignValidator;
    private final ContractSigningTx contractSigningTx;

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
     * {@inheritDoc}
     */
    @Override
    public ContractFile getContractPdf(UUID projectId) {
        log.info("getContractPdf - start: project={}", projectId);
        Contract contract = contractRepository.findByProjectId(projectId)
                .filter(c -> c.getFileKey() != null && !c.getFileKey().isBlank())
                .orElseThrow(() -> {
                    log.warn("getContractPdf - no generated contract for project={}", projectId);
                    return new AppException(ErrorCode.CONTRACT_NOT_FOUND);
                });
        StorageService.StoredObject object;
        try {
            object = storageService.getObject(contract.getFileKey());
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("getContractPdf - contract object missing in storage for project={}", projectId);
                throw new AppException(ErrorCode.CONTRACT_NOT_FOUND, e);
            }
            throw e;
        }
        log.info("getContractPdf - end: project={}", projectId);
        return new ContractFile(object.content(), contract.getContractNumber() + ".pdf");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void regenerate(UUID projectId, UUID actorId, SignerInfo signerInfo) {
        log.info("regenerate - start: project={}", projectId);
        contractGenerationTx.regenerate(projectId, actorId, signerInfo);
        log.info("regenerate - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void customerSign(UUID projectId, UUID actorId, CustomerSignRequest request) {
        log.info("customerSign - start: project={}", projectId);
        ValidatedSign sign = customerSignValidator.validate(request);
        contractSigningTx.customerSign(projectId, actorId, sign.png(), sign.signPlace());
        log.info("customerSign - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void fisSign(UUID projectId, UUID adminId, FisSignRequest request) {
        log.info("fisSign - start: project={}", projectId);
        byte[] png = SignatureImageValidator.validate(request == null ? null : request.getSignatureImage());
        contractSigningTx.fisSign(projectId, adminId, png);
        log.info("fisSign - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void verifyIdentity(UUID projectId, UUID adminId) {
        log.info("verifyIdentity - start: project={}", projectId);
        boolean recorded = contractSigningTx.verifyIdentity(projectId, adminId);
        log.info("verifyIdentity - end: project={} recorded={}", projectId, recorded);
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

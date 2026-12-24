package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.service.ContractGenerationTx;
import com.orivo.OS.service.ContractRecordService;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.IdentityVerificationInput;
import com.orivo.OS.service.CustomerSignValidator;
import com.orivo.OS.service.CustomerSignValidator.ValidatedSign;
import com.orivo.OS.service.ProjectStatusPolicy;
import com.orivo.OS.service.SignCodeService;
import com.orivo.OS.service.SignatureImageValidator;
import com.orivo.OS.service.StorageService;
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
    private final SignCodeService signCodeService;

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
    public void customerSign(UUID projectId, UUID actorId, CustomerSignRequest request, ClientInfo client) {
        log.info("customerSign - start: project={}", projectId);
        ValidatedSign sign = customerSignValidator.validate(request);
        String otpCode = SignCodeService.requireWellFormed(request.getOtpCode());
        signCodeService.verifyForContract(projectId, actorId, otpCode);
        try {
            contractSigningTx.customerSign(projectId, actorId, sign.png(), sign.signPlace(), otpCode, client);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.DOCUMENT_CHANGED) {
                throw signCodeService.documentChanged(projectId, e);
            }
            throw e;
        }
        log.info("customerSign - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SignCodeResponse requestSignCode(UUID projectId, UUID actorId, String clientIp) {
        return signCodeService.sendForContract(projectId, actorId, clientIp);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void orivoSign(UUID projectId, UUID adminId, OrivoSignRequest request) {
        log.info("orivoSign - start: project={}", projectId);
        byte[] png = SignatureImageValidator.validate(request == null ? null : request.getSignatureImage());
        contractSigningTx.orivoSign(projectId, adminId, png);
        log.info("orivoSign - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void verifyIdentity(UUID projectId, UUID adminId, IdentityVerificationRequest request) {
        log.info("verifyIdentity - start: project={}", projectId);
        IdentityVerificationInput input = IdentityVerificationInput.from(request);
        boolean recorded = contractSigningTx.verifyIdentity(projectId, adminId, input);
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
        ProjectStatusPolicy.requireActive(project);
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

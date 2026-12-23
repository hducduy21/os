package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ContractGenerationTx;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.ContractTemplateDataBuilder;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.ProjectStatusPolicy;
import com.orivo.OS.service.SignerInfoPrintCheck;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.service.StorageKeys;
import com.orivo.OS.service.StorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Default {@link ContractGenerationTx}: lock, guards, render, private upload, record update, step change and
 * the one-time "Contract ready" notification event (delivered after commit), all in one {@code REQUIRES_NEW} transaction.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractGenerationTxImpl implements ContractGenerationTx {

    static final String PDF_CONTENT_TYPE = "application/pdf";
    /** Activity text of a successful regeneration; never contains the submitted values (US-38). */
    static final String SIGNER_INFO_SUBMITTED_ACTION = "Signer information submitted";

    /** Contract dates use Vietnam time. */

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ProjectStateMachine projectStateMachine;
    private final ContractPdfService contractPdfService;
    private final ContractTemplateDataBuilder templateDataBuilder;
    private final StorageService storageService;
    private final ApplicationEventPublisher eventPublisher;
    private final EntityManager entityManager;
    private final Clock clock;
    private final ProjectActivityService projectActivityService;
    private final SigningCodeTx signingCodeTx;
    private final SignerInfoPrintCheck signerInfoPrintCheck;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generateLocked(UUID projectId) {
        log.info("generateLocked - start: project={}", projectId);
        Project project = lockProject(projectId);
        ProjectStatusPolicy.requireActive(project);
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> {
                    log.error("generateLocked - no contract record for project={}", projectId);
                    return new AppException(ErrorCode.CONTRACT_GENERATION_FAILED);
                });
        // the record may be cached in the persistence context (ensureFor, open-in-view): reload it under the lock
        entityManager.refresh(contract);
        boolean hasFile = contract.getFileKey() != null && !contract.getFileKey().isBlank();
        ProjectStep step = project.getStep();
        if (!ContractGenerationTx.isGeneratable(step, hasFile)) {
            log.warn("generateLocked - rejected project={} step={} recordHasFile={}", projectId, step, hasFile);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        boolean firstGeneration = GENERATABLE_STEPS.contains(step);
        if (step == ProjectStep.CONFIRM_PRICE_CONFIRMED) {
            projectStateMachine.transition(project, ProjectStep.CONFIRM_PRICE_CONFIRMED,
                    ProjectStep.CONFIRM_CONTRACT_GENERATING);
        }

        // generation never sends signer info (US-37): only the customer's regenerate (US-38) passes a snapshot
        LocalDate signDate = AppTime.businessToday(clock);
        byte[] pdf = render(project, contract, null, signDate);
        String key = StorageKeys.projectContract(projectId);
        uploadContract(key, pdf, projectId);

        contract.setFileKey(key);
        contract.setRevision(contract.getRevision() + 1);
        contract.setSignDate(signDate);
        contract.setGeneratedAt(AppTime.nowUtc(clock));
        contractRepository.save(contract);

        if (firstGeneration) {
            projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_GENERATING,
                    ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
            projectRepository.save(project);
            // "Contract ready" (C2) is delivered after this transaction commits; first generation only (US-45)
            eventPublisher.publishEvent(NotificationEvents.contractReady(project, contract));
        } else {
            log.info("generateLocked - legacy project={} regenerated, step kept, no notification", projectId);
        }
        log.info("generateLocked - end: project={} number={}", projectId, contract.getContractNumber());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void regenerate(UUID projectId, UUID actorId, SignerInfo signerInfo) {
        log.info("regenerate - start: project={}", projectId);
        Project project = lockProject(projectId);
        User owner = project.getCustomer();
        if (owner == null || actorId == null || !actorId.equals(owner.getId())) {
            log.warn("regenerate - rejected project={}: caller is not the owner", projectId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ProjectStatusPolicy.requireActive(project);
        if (!SIGNER_INFO_STEPS.contains(project.getStep()) || project.getCustomerSignedAt() != null) {
            log.warn("regenerate - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        entityManager.refresh(contract);
        if (contract.getFileKey() == null || contract.getFileKey().isBlank()) {
            log.warn("regenerate - record of project={} has no file", projectId);
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }
        if (project.getCountry() == CustomerCountry.GLOBAL) {
            signerInfoPrintCheck.requirePrintable(signerInfo);
        }

        LocalDateTime now = AppTime.nowUtc(clock);
        // VN calendar date, never now.toLocalDate(): now is UTC and lags VN by 7 h (SD-epic-3 §21.2)
        LocalDate signDate = AppTime.businessToday(clock);
        SignerInfo snapshot = copyOf(signerInfo, now);

        // render and upload before any DB write; the new key becomes current only with the commit
        byte[] pdf = renderWithSigner(project, contract, snapshot, signDate, projectId);
        String key = StorageKeys.projectContract(projectId);
        uploadContract(key, pdf, projectId);

        contract.setFileKey(key);
        contract.setRevision(contract.getRevision() + 1);
        contract.setSignerInfo(snapshot);
        contract.setSignerInfoSubmittedAt(now);
        contract.setSignDate(signDate);
        contract.setGeneratedAt(now);
        contractRepository.save(contract);

        // an emailed signing code belongs to the previous document (US-119)
        signingCodeTx.voidOpen(projectId, SigningOtpVoidReason.DOCUMENT_CHANGED);

        // separate instance: the profile may change later without touching the contract snapshot
        owner.setSignerInfo(copyOf(snapshot, now));
        entityManager.merge(owner);

        // a verification belongs to the previous document; its activity entry stays
        project.setIdentityVerifiedAt(null);
        project.setIdentityVerifiedBy(null);
        project.setIdentityVerificationMethod(null);
        project.setIdentityVerificationNote(null);
        projectStateMachine.transition(project, SIGNER_INFO_STEPS,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        projectRepository.save(project);

        projectActivityService.record(project, owner, SIGNER_INFO_SUBMITTED_ACTION);
        eventPublisher.publishEvent(
                NotificationEvents.identityVerificationRequired(project, contract, owner.getId()));
        log.info("regenerate - end: project={} number={}", projectId, contract.getContractNumber());
    }

    /** The only render call: first generation, regeneration and retry all choose the template here (US-135). */
    private byte[] render(Project project, Contract contract, SignerInfo signer, LocalDate signDate) {
        return contractPdfService.render(templateDataBuilder.build(project, contract, signer, signDate),
                contract.getContractType(), project.getCountry());
    }

    private byte[] renderWithSigner(Project project, Contract contract, SignerInfo snapshot, LocalDate signDate,
                                    UUID projectId) {
        try {
            return render(project, contract, snapshot, signDate);
        } catch (AppException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("renderWithSigner - render failed for project {}", projectId, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }

    private static SignerInfo copyOf(SignerInfo source, LocalDateTime updatedAt) {
        return SignerInfo.builder()
                .name(source.getName())
                .idType(source.getIdType())
                .idNumber(source.getIdNumber())
                .phone(source.getPhone())
                .email(source.getEmail())
                .address(source.getAddress())
                .updatedAt(updatedAt)
                .build();
    }

    /**
     * Loads the project and takes its row lock, reloading the state: the entity may already be cached in
     * the persistence context (open-in-view, facade precheck), where a plain {@code SELECT ... FOR UPDATE}
     * would keep stale state.
     *
     * @param projectId the project ID
     * @return the locked, fresh project
     */
    private Project lockProject(UUID projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        return project;
    }

    private void uploadContract(String key, byte[] pdf, UUID projectId) {
        try {
            storageService.putBytes(key, pdf, PDF_CONTENT_TYPE);
        } catch (RuntimeException e) {
            log.error("uploadContract - R2 upload failed for project {} key {}", projectId, key, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }
}

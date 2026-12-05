package com.fis.OS.service.impl;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.SignerInfo;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ContractGenerationTx;
import com.fis.OS.service.ContractPdfService;
import com.fis.OS.service.ContractTemplateDataBuilder;
import com.fis.OS.service.NotificationService;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.StorageKeys;
import com.fis.OS.service.StorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Default {@link ContractGenerationTx}: lock, guards, render, private upload, record update, step change and
 * the one-time "Contract ready" notification, all in one {@code REQUIRES_NEW} transaction.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractGenerationTxImpl implements ContractGenerationTx {

    static final String PDF_CONTENT_TYPE = "application/pdf";
    static final String CONTRACT_READY_TITLE = "Contract ready";
    static final String CONTRACT_READY_BODY = "The contract for project \"%s\" is ready. Please review and sign it.";
    /** Activity text of a successful regeneration; never contains the submitted values (US-38). */
    static final String SIGNER_INFO_SUBMITTED_ACTION = "Signer information submitted";

    /** Contract dates use Vietnam time. */
    static final ZoneId CONTRACT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ProjectStateMachine projectStateMachine;
    private final ContractPdfService contractPdfService;
    private final ContractTemplateDataBuilder templateDataBuilder;
    private final StorageService storageService;
    private final NotificationService notificationService;
    private final EntityManager entityManager;
    private final Clock clock;
    private final ProjectActivityService projectActivityService;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generateLocked(UUID projectId) {
        log.info("generateLocked - start: project={}", projectId);
        Project project = lockProject(projectId);
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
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
        LocalDate signDate = LocalDate.now(clock.withZone(CONTRACT_ZONE));
        byte[] pdf = contractPdfService.render(templateDataBuilder.build(project, contract, null, signDate));
        String key = StorageKeys.projectContract(projectId);
        uploadContract(key, pdf, projectId);

        contract.setFileKey(key);
        contract.setSignDate(signDate);
        contract.setGeneratedAt(LocalDateTime.now(clock.withZone(CONTRACT_ZONE)));
        contractRepository.save(contract);

        if (firstGeneration) {
            projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_GENERATING,
                    ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
            projectRepository.save(project);
            notificationService.createNotification(project.getCustomer(), CONTRACT_READY_TITLE,
                    String.format(CONTRACT_READY_BODY, project.getName()), NotificationKind.GENERAL,
                    project.getName(), project.getId());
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
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN) {
            log.warn("regenerate - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        entityManager.refresh(contract);
        String key = contract.getFileKey();
        if (key == null || key.isBlank()) {
            log.warn("regenerate - record of project={} has no file", projectId);
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }

        LocalDateTime now = LocalDateTime.now(clock.withZone(CONTRACT_ZONE));
        LocalDate signDate = now.toLocalDate();
        SignerInfo snapshot = copyOf(signerInfo, now);

        // render and upload before any DB write: a failure leaves record, profile and PDF untouched
        byte[] pdf = renderWithSigner(project, contract, snapshot, signDate, projectId);
        uploadContract(key, pdf, projectId);

        contract.setSignerInfo(snapshot);
        contract.setSignerInfoSubmittedAt(now);
        contract.setSignDate(signDate);
        contract.setGeneratedAt(now);
        contractRepository.save(contract);

        // separate instance: the profile may change later without touching the contract snapshot
        owner.setSignerInfo(copyOf(snapshot, now));
        entityManager.merge(owner);

        projectActivityService.record(project, owner, SIGNER_INFO_SUBMITTED_ACTION);
        log.info("regenerate - end: project={} number={}", projectId, contract.getContractNumber());
    }

    private byte[] renderWithSigner(Project project, Contract contract, SignerInfo snapshot, LocalDate signDate,
                                    UUID projectId) {
        try {
            return contractPdfService.render(templateDataBuilder.build(project, contract, snapshot, signDate));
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

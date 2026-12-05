package com.fis.OS.service.impl;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ContractPdfService;
import com.fis.OS.service.ContractService;
import com.fis.OS.service.NotificationService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.StorageKeys;
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ContractService}: orchestrates rendering, private storage, step change and notification.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractServiceImpl implements ContractService {

    static final String PDF_CONTENT_TYPE = "application/pdf";
    static final String CONTRACT_READY_TITLE = "Contract ready";
    static final String CONTRACT_READY_BODY = "The contract for project \"%s\" is ready. Please review and sign it.";

    /** Steps from which a contract may be generated (migrated rows stay at PRICE_CONFIRMED). */
    private static final Set<ProjectStep> GENERATABLE_STEPS = EnumSet.of(
            ProjectStep.CONFIRM_PRICE_CONFIRMED, ProjectStep.CONFIRM_CONTRACT_GENERATING);

    private final ProjectRepository projectRepository;
    private final ProjectStateMachine projectStateMachine;
    private final ContractPdfService contractPdfService;
    private final StorageService storageService;
    private final NotificationService notificationService;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generate(UUID projectId) {
        log.info("generate - start: project={}", projectId);
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        if (project.getStep() == null || !GENERATABLE_STEPS.contains(project.getStep())) {
            log.warn("generate - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (project.getStep() == ProjectStep.CONFIRM_PRICE_CONFIRMED) {
            projectStateMachine.transition(project, ProjectStep.CONFIRM_PRICE_CONFIRMED,
                    ProjectStep.CONFIRM_CONTRACT_GENERATING);
        }

        byte[] pdf = contractPdfService.render(project);
        String key = StorageKeys.projectContract(projectId);
        uploadContract(key, pdf, projectId);

        project.setContractFileKey(key);
        projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_GENERATING,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        projectRepository.save(project);
        notificationService.createNotification(project.getCustomer(), CONTRACT_READY_TITLE,
                String.format(CONTRACT_READY_BODY, project.getName()), NotificationKind.GENERAL, project.getName(),
                project.getId());
        log.info("generate - end: project={}", projectId);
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

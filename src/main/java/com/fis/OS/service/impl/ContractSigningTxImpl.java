package com.fis.OS.service.impl;

import com.fis.OS.service.AppTime;
import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.ContractSigningTx;
import com.fis.OS.service.NotificationService;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.SignOverlay;
import com.fis.OS.service.SignedPdfStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Default {@link ContractSigningTx}: lock, guards, PDF overlay (one overwrite), record/project update, step change,
 * activity and admin notifications in one transaction (US-21, SD-epic-3 §5.3, §20.2); identity-verification request
 * (US-22) and FIS sign (US-23, §22.3). Default propagation on purpose:
 * called without a surrounding transaction, it runs on the request's open-in-view {@code EntityManager}, so the
 * project refreshed under the lock is the instance the controller's {@code getProjectById} returns afterwards (a
 * {@code REQUIRES_NEW} transaction would leave the stale pre-sign step cached for the response).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractSigningTxImpl implements ContractSigningTx {

    static final String CUSTOMER_SIGNED_TITLE = "Customer signed";
    static final String CUSTOMER_SIGNED_BODY =
            "The customer signed the contract for project \"%s\". Please verify their identity.";
    /** Activity text; never contains the place or any signer value. */
    static final String CUSTOMER_SIGNED_ACTION = "Customer signed the contract";
    /** Activity text of the owner's identity-verification request (US-22); no values. */
    static final String IDENTITY_VERIFICATION_REQUESTED_ACTION = "Customer requested identity verification";
    /** Activity text of the FIS signature (US-23); no values. */
    static final String FIS_SIGNED_ACTION = "FIS signed the contract";

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine projectStateMachine;
    private final SignedPdfStore signedPdfStore;
    private final NotificationService notificationService;
    private final ProjectActivityService projectActivityService;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void customerSign(UUID projectId, UUID actorId, byte[] png, String signPlace) {
        log.info("customerSign - start: project={}", projectId);
        Project project = lockProject(projectId);
        User owner = project.getCustomer();
        if (owner == null || actorId == null || !actorId.equals(owner.getId())) {
            log.warn("customerSign - rejected project={}: caller is not the owner", projectId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN) {
            log.warn("customerSign - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        entityManager.refresh(contract);
        String key = contract.getFileKey();
        if (key == null || key.isBlank()) {
            log.warn("customerSign - record of project={} has no file", projectId);
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }
        if (contract.getSignerInfoSubmittedAt() == null) {
            log.warn("customerSign - rejected project={}: signer info not submitted", projectId);
            throw new AppException(ErrorCode.SIGNER_INFO_REQUIRED);
        }

        // overlay before any DB write: a missing token or render failure leaves PDF and DB untouched
        signPdf(key, new SignOverlay(png, CUSTOMER_SIGN_TOKEN,
                new SignOverlay.TextOverlay(SIGN_PLACE_TOKEN, signPlace)), projectId);

        LocalDateTime now = AppTime.nowUtc(clock);
        contract.setSignPlace(signPlace);
        contractRepository.save(contract);
        project.setCustomerSignedAt(now);
        projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        projectRepository.save(project);
        projectActivityService.record(project, owner, CUSTOMER_SIGNED_ACTION);
        int notified = notifyAdmins(project);
        log.info("customerSign - end: project={} adminsNotified={}", projectId, notified);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean requestIdentityVerification(UUID projectId, UUID callerId) {
        log.info("requestIdentityVerification - start: project={}", projectId);
        Project project = lockProject(projectId);
        User owner = project.getCustomer();
        if (owner == null || callerId == null || !callerId.equals(owner.getId())) {
            log.warn("requestIdentityVerification - rejected project={}: caller is not the owner", projectId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION) {
            log.warn("requestIdentityVerification - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (project.getIdentityVerificationRequestedAt() != null) {
            log.info("requestIdentityVerification - end: project={} already requested", projectId);
            return false;
        }
        project.setIdentityVerificationRequestedAt(AppTime.nowUtc(clock));
        project.setIdentityVerificationRequestedBy(owner);
        projectRepository.save(project);
        projectActivityService.record(project, owner, IDENTITY_VERIFICATION_REQUESTED_ACTION);
        log.info("requestIdentityVerification - end: project={} requested", projectId);
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void fisSign(UUID projectId, UUID adminId, byte[] png) {
        log.info("fisSign - start: project={}", projectId);
        Project project = lockProject(projectId);
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new AppException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION) {
            log.warn("fisSign - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (project.getIdentityVerificationRequestedAt() == null) {
            log.warn("fisSign - rejected project={}: identity verification not requested", projectId);
            throw new AppException(ErrorCode.IDENTITY_VERIFICATION_NOT_REQUESTED);
        }
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        entityManager.refresh(contract);
        String key = contract.getFileKey();
        if (key == null || key.isBlank()) {
            log.warn("fisSign - record of project={} has no file", projectId);
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("fisSign - rejected project={}: signing admin not found", projectId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        // overlay before any DB write: a missing token or render failure leaves PDF and DB untouched
        signPdf(key, SignOverlay.image(png, FIS_SIGN_TOKEN), projectId);

        project.setFisSignedBy(admin);
        project.setFisSignedAt(AppTime.nowUtc(clock));
        projectStateMachine.completeContractSigning(project);
        projectRepository.save(project);
        projectActivityService.record(project, admin, FIS_SIGNED_ACTION);
        log.info("fisSign - end: project={} stage={} step={}", projectId, project.getStage(), project.getStep());
    }

    private void signPdf(String key, SignOverlay overlay, UUID projectId) {
        try {
            signedPdfStore.signAt(key, overlay);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("signPdf - contract object missing in storage for project={}", projectId);
                throw new AppException(ErrorCode.CONTRACT_NOT_FOUND, e);
            }
            throw e;
        } catch (RuntimeException e) {
            log.error("signPdf - signing failed for project={}", projectId, e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
    }

    /**
     * Sends one "Customer signed" notification to every admin (deduplicated by ID).
     *
     * @param project the signed project
     * @return the number of admins notified
     */
    private int notifyAdmins(Project project) {
        Map<UUID, User> admins = new LinkedHashMap<>();
        for (User admin : userRepository.findByRole(Role.ADMIN)) {
            admins.putIfAbsent(admin.getId(), admin);
        }
        String body = String.format(CUSTOMER_SIGNED_BODY, project.getName());
        admins.values().forEach(admin -> notificationService.createNotification(admin, CUSTOMER_SIGNED_TITLE, body,
                NotificationKind.GENERAL, project.getName(), project.getId()));
        return admins.size();
    }

    /**
     * Loads the project and takes its row lock, reloading the state (open-in-view and {@code @PreAuthorize} may
     * have cached a stale copy).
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
}

package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.IdentityVerificationInput;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.ProjectStatusPolicy;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
import com.orivo.OS.service.StorageKeys;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Default {@link ContractSigningTx}: lock, guards, signed PDF under a new key, record/project update, step change,
 * activity and the admin notification event (delivered after commit) in one transaction (US-21, SD-epic-3 §5.3, §20.2); admin identity verification
 * (US-116, §24.2) and Orivo sign (US-23). Default propagation on purpose:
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

    /** Activity text; never contains the place or any signer value. */
    static final String CUSTOMER_SIGNED_ACTION = "Customer signed the contract";
    /** Activity text of the admin's identity verification; never contains the method or note. */
    static final String IDENTITY_VERIFIED_ACTION = "Identity verified by Orivo";
    /** Activity text of the Orivo signature (US-23); no values. */
    static final String ORIVO_SIGNED_ACTION = "Orivo signed the contract";

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine projectStateMachine;
    private final SignedPdfStore signedPdfStore;
    private final ApplicationEventPublisher eventPublisher;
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
        ProjectStatusPolicy.requireActive(project);
        boolean waitingForVerification = project.getIdentityVerifiedAt() == null
                && project.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;
        if (project.getCustomerSignedAt() != null || !(waitingForVerification
                || project.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)) {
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
        if (project.getIdentityVerifiedAt() == null) {
            log.warn("customerSign - rejected project={}: identity not verified", projectId);
            throw new AppException(ErrorCode.IDENTITY_NOT_VERIFIED);
        }

        // a new object per signature: until file_key is committed the unsigned PDF stays the current one
        String signedKey = StorageKeys.projectContract(projectId);
        signPdf(key, signedKey, new SignOverlay(png, CUSTOMER_SIGN_TOKEN,
                new SignOverlay.TextOverlay(SIGN_PLACE_TOKEN, signPlace)), projectId);

        LocalDateTime now = AppTime.nowUtc(clock);
        contract.setFileKey(signedKey);
        contract.setSignPlace(signPlace);
        contractRepository.save(contract);
        project.setCustomerSignedAt(now);
        projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN);
        projectRepository.save(project);
        projectActivityService.record(project, owner, CUSTOMER_SIGNED_ACTION);
        // "Customer signed" (A3) goes to ACTIVE admins after this transaction commits (US-45)
        eventPublisher.publishEvent(NotificationEvents.customerSigned(project, contract, owner.getId()));
        log.info("customerSign - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean verifyIdentity(UUID projectId, UUID adminId, IdentityVerificationInput input) {
        log.info("verifyIdentity - start: project={}", projectId);
        Project project = lockProject(projectId);
        ProjectStatusPolicy.requireActive(project);
        Contract contract = contractRepository.findByProjectId(projectId).orElse(null);
        if (contract != null) {
            entityManager.refresh(contract);
        }
        if (contract == null || contract.getSignerInfoSubmittedAt() == null) {
            log.warn("verifyIdentity - rejected project={}: signer info not submitted", projectId);
            throw new AppException(ErrorCode.SIGNER_INFO_REQUIRED);
        }
        if (contract.getRevision() != input.documentRevision()) {
            log.warn("verifyIdentity - rejected project={}: document revision changed", projectId);
            throw new AppException(ErrorCode.DOCUMENT_CHANGED);
        }
        if (project.getIdentityVerifiedAt() != null) {
            log.info("verifyIdentity - end: project={} already verified", projectId);
            return false;
        }
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION) {
            log.warn("verifyIdentity - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("verifyIdentity - rejected project={}: verifying admin not found", projectId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        project.setIdentityVerifiedAt(AppTime.nowUtc(clock));
        project.setIdentityVerifiedBy(admin);
        project.setIdentityVerificationMethod(input.method());
        project.setIdentityVerificationNote(input.note());
        // signed before US-116: the customer already signed, only Orivo is left
        boolean customerSigned = project.getCustomerSignedAt() != null;
        projectStateMachine.transition(project, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION,
                customerSigned ? ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN
                        : ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        projectRepository.save(project);
        projectActivityService.record(project, admin, IDENTITY_VERIFIED_ACTION);
        if (!customerSigned) {
            // the text asks the owner to sign
            eventPublisher.publishEvent(NotificationEvents.identityVerified(project, contract, admin.getId()));
        }
        log.info("verifyIdentity - end: project={} verified", projectId);
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void orivoSign(UUID projectId, UUID adminId, byte[] png) {
        log.info("orivoSign - start: project={}", projectId);
        Project project = lockProject(projectId);
        ProjectStatusPolicy.requireActive(project);
        // AWAITING_IDENTITY_VERIFICATION only for a contract signed before US-116
        if (project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN
                && project.getStep() != ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION) {
            log.warn("orivoSign - rejected project={} step={}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (project.getIdentityVerifiedAt() == null) {
            log.warn("orivoSign - rejected project={}: identity not verified", projectId);
            throw new AppException(ErrorCode.IDENTITY_NOT_VERIFIED);
        }
        if (project.getCustomerSignedAt() == null) {
            log.warn("orivoSign - rejected project={}: customer has not signed", projectId);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        Contract contract = contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        entityManager.refresh(contract);
        String key = contract.getFileKey();
        if (key == null || key.isBlank()) {
            log.warn("orivoSign - record of project={} has no file", projectId);
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("orivoSign - rejected project={}: signing admin not found", projectId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        // a new object per signature: until file_key is committed the unsigned PDF stays the current one
        String signedKey = StorageKeys.projectContract(projectId);
        signPdf(key, signedKey, SignOverlay.image(png, ORIVO_SIGN_TOKEN), projectId);

        contract.setFileKey(signedKey);
        contractRepository.save(contract);
        project.setOrivoSignedBy(admin);
        project.setOrivoSignedAt(AppTime.nowUtc(clock));
        projectStateMachine.completeContractSigning(project);
        projectRepository.save(project);
        projectActivityService.record(project, admin, ORIVO_SIGNED_ACTION);
        // one owner event for "signed + moved to BUILD", delivered after commit (US-46, no separate stage event)
        eventPublisher.publishEvent(NotificationEvents.contractSigned(project, contract, admin.getId()));
        log.info("orivoSign - end: project={} stage={} step={}", projectId, project.getStage(), project.getStep());
    }

    private void signPdf(String key, String signedKey, SignOverlay overlay, UUID projectId) {
        try {
            signedPdfStore.signAt(key, signedKey, overlay, null);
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

package com.orivo.OS.service;

import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;

import java.util.UUID;

/**
 * When the owner may sign the main contract (US-21, US-116, US-119): shared by the code request, the read-only precheck
 * and the signing transaction, so the three can never disagree. Pure static.
 *
 * @author Claude Code
 */
@Slf4j
public final class ContractSignGuard {

    private ContractSignGuard() {
    }

    /**
     * Checks the project: owner, ACTIVE, not signed yet and at the customer's signing step (or waiting for the admin's
     * verification, which {@link #requireDocument} then reports as {@code IDENTITY_NOT_VERIFIED}).
     *
     * @param project the project
     * @param actorId the caller
     * @return the owner
     * @throws AppException {@code FORBIDDEN_ACCESS}, {@code PROJECT_PAUSED}, {@code PROJECT_NOT_ACTIVE},
     *                      {@code INVALID_STEP}
     */
    public static User requireOwnerAtStep(Project project, UUID actorId) {
        User owner = project.getCustomer();
        if (owner == null || actorId == null || !actorId.equals(owner.getId())) {
            log.warn("requireOwnerAtStep - rejected project={}: caller is not the owner", project.getId());
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ProjectStatusPolicy.requireActive(project);
        boolean waitingForVerification = project.getIdentityVerifiedAt() == null
                && project.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;
        if (project.getCustomerSignedAt() != null || !(waitingForVerification
                || project.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)) {
            log.warn("requireOwnerAtStep - rejected project={} step={}", project.getId(), project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        return owner;
    }

    /**
     * Checks the document: file present, signer information submitted, identity verified.
     *
     * @param project  the project
     * @param contract its contract record
     * @return the document version to sign
     * @throws AppException {@code CONTRACT_NOT_FOUND}, {@code SIGNER_INFO_REQUIRED}, {@code IDENTITY_NOT_VERIFIED}
     */
    public static SigningDocument requireDocument(Project project, Contract contract) {
        String key = contract.getFileKey();
        if (key == null || key.isBlank()) {
            log.warn("requireDocument - record of project={} has no file", project.getId());
            throw new AppException(ErrorCode.CONTRACT_NOT_FOUND);
        }
        if (contract.getSignerInfoSubmittedAt() == null) {
            log.warn("requireDocument - rejected project={}: signer info not submitted", project.getId());
            throw new AppException(ErrorCode.SIGNER_INFO_REQUIRED);
        }
        if (project.getIdentityVerifiedAt() == null) {
            log.warn("requireDocument - rejected project={}: identity not verified", project.getId());
            throw new AppException(ErrorCode.IDENTITY_NOT_VERIFIED);
        }
        return new SigningDocument(project.getId(), null, contract.getRevision(), key);
    }
}

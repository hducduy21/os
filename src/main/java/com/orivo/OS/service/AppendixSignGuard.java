package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;

/**
 * When the owner may sign a Change Request appendix (US-28, US-117, US-120): shared by the code request, the read-only
 * precheck and the signing transaction, so the three can never disagree. Owner, project status and CR status are
 * checked before by {@link ChangeRequestGuard}. Pure static.
 *
 * @author Claude Code
 */
@Slf4j
public final class AppendixSignGuard {

    private AppendixSignGuard() {
    }

    /**
     * Checks step, file and identity verification of this appendix (the contract's verification never counts).
     *
     * @param cr the CR returned by {@link ChangeRequestGuard}
     * @return the document version to sign
     * @throws AppException {@code INVALID_STEP} (also when already signed), {@code APPENDIX_NOT_FOUND},
     *                      {@code IDENTITY_NOT_VERIFIED}
     */
    public static SigningDocument requireDocument(ChangeRequest cr) {
        boolean waitingForVerification = cr.getIdentityVerifiedAt() == null
                && cr.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;
        if (cr.getCustomerSignedAt() != null || !(waitingForVerification
                || cr.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)) {
            log.warn("requireDocument - rejected cr={} step={}", cr.getId(), cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        String key = cr.getAppendixFileKey();
        if (key == null || key.isBlank()) {
            log.warn("requireDocument - cr={} has no appendix", cr.getId());
            throw new AppException(ErrorCode.APPENDIX_NOT_FOUND);
        }
        if (cr.getIdentityVerifiedAt() == null) {
            log.warn("requireDocument - rejected cr={}: identity not verified", cr.getId());
            throw new AppException(ErrorCode.IDENTITY_NOT_VERIFIED);
        }
        return new SigningDocument(cr.getProject().getId(), cr.getId(), cr.getAppendixRevision(), key);
    }
}

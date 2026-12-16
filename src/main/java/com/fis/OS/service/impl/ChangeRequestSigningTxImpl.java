package com.fis.OS.service.impl;

import com.fis.OS.entity.ChangeRequest;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ChangeRequestRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.AppTime;
import com.fis.OS.service.ChangeRequestGuard;
import com.fis.OS.service.ChangeRequestMapper;
import com.fis.OS.service.ChangeRequestSigningTx;
import com.fis.OS.service.ContractSigningTx;
import com.fis.OS.service.NotificationEvents;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.SignOverlay;
import com.fis.OS.service.SignedPdfStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * Default {@link ChangeRequestSigningTx} (SD-epic-4 §4.3): customer sign (US-28), identity verification (US-29). Only the CR row is locked; the project and its contract
 * are never written. Default propagation on purpose (see the interface).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestSigningTxImpl implements ChangeRequestSigningTx {

    /** Activity suffix after the CR code; never the place or any signer value. */
    static final String CUSTOMER_SIGNED_ACTION = " appendix signed by customer";
    /** Activity suffix of the identity verification (US-29); no values. */
    static final String IDENTITY_VERIFIED_ACTION = " identity verified by FIS";

    private final ChangeRequestGuard guard;
    private final ChangeRequestRepository changeRequestRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine stateMachine;
    private final SignedPdfStore signedPdfStore;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void customerSign(UUID crId, UUID ownerId, byte[] png, String signPlace) {
        log.info("customerSign - start: cr={}", crId);
        ChangeRequest cr = guard.lockForOwner(crId, ownerId);
        requireStep(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN, "customerSign");
        String key = appendixKey(cr);

        // overlay before any DB write: a missing token or render failure leaves PDF and DB untouched
        signPdf(key, new SignOverlay(png, ContractSigningTx.CUSTOMER_SIGN_TOKEN,
                new SignOverlay.TextOverlay(ContractSigningTx.SIGN_PLACE_TOKEN, signPlace)), crId);

        Project project = cr.getProject();
        cr.setSignPlace(signPlace);
        cr.setCustomerSignedAt(AppTime.nowUtc(clock));
        stateMachine.transition(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        changeRequestRepository.save(cr);
        projectActivityService.record(project, project.getCustomer(),
                ChangeRequestMapper.code(cr.getSeq()) + CUSTOMER_SIGNED_ACTION);
        eventPublisher.publishEvent(NotificationEvents.crCustomerSigned(cr, project, ownerId));
        log.info("customerSign - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean verifyIdentity(UUID crId, UUID adminId) {
        log.info("verifyIdentity - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        requireStep(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, "verifyIdentity");
        if (cr.getIdentityVerifiedAt() != null) {
            log.info("verifyIdentity - end: cr={} already verified", crId);
            return false;
        }
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("verifyIdentity - rejected cr={}: verifying admin not found", crId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        cr.setIdentityVerifiedAt(AppTime.nowUtc(clock));
        cr.setIdentityVerifiedBy(admin);
        changeRequestRepository.save(cr);
        projectActivityService.record(cr.getProject(), admin,
                ChangeRequestMapper.code(cr.getSeq()) + IDENTITY_VERIFIED_ACTION);
        log.info("verifyIdentity - end: cr={} verified", crId);
        return true;
    }

    private static void requireStep(ChangeRequest cr, ProjectStep expected, String action) {
        if (cr.getStep() != expected) {
            log.warn("{} - rejected cr={} step={}", action, cr.getId(), cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
    }

    private static String appendixKey(ChangeRequest cr) {
        String key = cr.getAppendixFileKey();
        if (key == null || key.isBlank()) {
            log.warn("appendixKey - cr={} has no appendix", cr.getId());
            throw new AppException(ErrorCode.APPENDIX_NOT_FOUND);
        }
        return key;
    }

    private void signPdf(String key, SignOverlay overlay, UUID crId) {
        try {
            signedPdfStore.signAt(key, overlay);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("signPdf - appendix object missing in storage for cr={}", crId);
                throw new AppException(ErrorCode.APPENDIX_NOT_FOUND, e);
            }
            throw e;
        } catch (RuntimeException e) {
            log.error("signPdf - signing failed for cr={}", crId, e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
    }
}

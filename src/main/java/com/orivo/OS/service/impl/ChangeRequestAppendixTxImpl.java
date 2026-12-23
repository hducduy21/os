package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.AppendixPdfService;
import com.orivo.OS.service.AppendixTemplateDataBuilder;
import com.orivo.OS.service.ChangeRequestAppendixTx;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.service.StorageKeys;
import com.orivo.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ChangeRequestAppendixTx}: CR lock + guards, render, private upload (a new object per generation, the
 * project contract is never written), CR update, step change, activity and the notification
 * events, all in one {@code REQUIRES_NEW} transaction (US-27-BE-2, SD-epic-4 §4.2). Only the CR row is locked.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestAppendixTxImpl implements ChangeRequestAppendixTx {

    static final String PDF_CONTENT_TYPE = "application/pdf";
    /** Activity suffix after the CR code; no values. */
    static final String APPENDIX_GENERATED_ACTION = " appendix generated";

    /** Steps that move to the identity verification once the PDF is stored. */
    private static final Set<ProjectStep> GENERATED_FROM = EnumSet.of(ProjectStep.CONFIRM_CONTRACT_GENERATING,
            ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
            ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);

    private final ChangeRequestGuard guard;
    private final ChangeRequestRepository changeRequestRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine stateMachine;
    private final AppendixTemplateDataBuilder templateDataBuilder;
    private final AppendixPdfService appendixPdfService;
    private final StorageService storageService;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final SigningCodeTx signingCodeTx;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generateLocked(UUID crId, UUID actorId) {
        log.info("generateLocked - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        ProjectStep step = cr.getStep();
        if (!ChangeRequestAppendixTx.isGeneratable(cr)) {
            log.warn("generateLocked - rejected cr={} step={} revision={}", crId, step, cr.getAppendixRevision());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (step == ProjectStep.CONFIRM_PRICE_CONFIRMED) {
            stateMachine.transition(cr, ProjectStep.CONFIRM_PRICE_CONFIRMED, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        }
        // an unsigned appendix from before the release (US-118): its owner was already asked to sign
        boolean replacesUnsigned = ChangeRequestAppendixTx.UNSIGNED_STEPS.contains(step);
        Project project = cr.getProject();
        Contract contract = contractRepository.findByProjectId(project.getId()).orElse(null);
        SignerInfo signer = contract != null ? contract.getSignerInfo() : null;
        String contractNumber = contract != null ? contract.getContractNumber() : null;
        LocalDate signDate = AppTime.businessToday(clock);

        // render and upload before any DB write: a failure rolls back and leaves the step unchanged
        byte[] pdf = appendixPdfService.render(
                templateDataBuilder.build(cr, project, signer, signDate, contractNumber), project.getCountry());
        String key = StorageKeys.changeRequestAppendix(project.getId(), crId);
        upload(key, pdf, crId);

        cr.setAppendixFileKey(key);
        cr.setAppendixRevision(cr.getAppendixRevision() + 1);
        cr.setAppendixGeneratedAt(AppTime.nowUtc(clock));
        // a verification belongs to the previous document; its activity entry stays
        cr.setIdentityVerifiedAt(null);
        cr.setIdentityVerifiedBy(null);
        cr.setIdentityVerificationMethod(null);
        cr.setIdentityVerificationNote(null);
        stateMachine.transition(cr, GENERATED_FROM, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        changeRequestRepository.save(cr);
        signingCodeTx.voidOpen(crId, SigningOtpVoidReason.DOCUMENT_CHANGED);
        projectActivityService.record(project, actor(actorId, project),
                ChangeRequestMapper.code(cr.getSeq()) + APPENDIX_GENERATED_ACTION);
        eventPublisher.publishEvent(replacesUnsigned ? NotificationEvents.crSigningProcessChanged(cr, project)
                : NotificationEvents.crAppendixReady(cr, project));
        eventPublisher.publishEvent(NotificationEvents.crVerificationRequired(cr, project));
        log.info("generateLocked - end: cr={} signer={}", crId, signer != null);
    }

    /** The triggering user; falls back to the project owner (the activity needs an actor). */
    private User actor(UUID actorId, Project project) {
        User actor = actorId == null ? null : userRepository.findById(actorId).orElse(null);
        return actor != null ? actor : project.getCustomer();
    }

    private void upload(String key, byte[] pdf, UUID crId) {
        try {
            storageService.putBytes(key, pdf, PDF_CONTENT_TYPE);
        } catch (RuntimeException e) {
            log.error("upload - R2 upload of the appendix failed for cr {}", crId, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }
}

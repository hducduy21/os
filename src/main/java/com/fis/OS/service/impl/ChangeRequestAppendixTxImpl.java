package com.fis.OS.service.impl;

import com.fis.OS.entity.ChangeRequest;
import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.SignerInfo;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ChangeRequestRepository;
import com.fis.OS.repository.ContractRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.AppTime;
import com.fis.OS.service.AppendixPdfService;
import com.fis.OS.service.AppendixTemplateDataBuilder;
import com.fis.OS.service.ChangeRequestAppendixTx;
import com.fis.OS.service.ChangeRequestGuard;
import com.fis.OS.service.ChangeRequestMapper;
import com.fis.OS.service.NotificationEvents;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.StorageKeys;
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Default {@link ChangeRequestAppendixTx}: CR lock + guards, render, private upload (one object per CR, the project
 * contract key is never written), CR update, step change, activity and the one-time {@code CR_APPENDIX_READY}
 * event, all in one {@code REQUIRES_NEW} transaction (US-27-BE-2, SD-epic-4 §4.2). Only the CR row is locked.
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

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generateLocked(UUID crId, UUID actorId) {
        log.info("generateLocked - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        ProjectStep step = cr.getStep();
        if (!GENERATABLE_STEPS.contains(step)) {
            log.warn("generateLocked - rejected cr={} step={}", crId, step);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (step == ProjectStep.CONFIRM_PRICE_CONFIRMED) {
            stateMachine.transition(cr, ProjectStep.CONFIRM_PRICE_CONFIRMED, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        }
        Project project = cr.getProject();
        SignerInfo signer = contractRepository.findByProjectId(project.getId())
                .map(Contract::getSignerInfo)
                .orElse(null);
        LocalDate signDate = AppTime.businessToday(clock);

        // render and upload before any DB write: a failure rolls back and leaves the CR at GENERATING
        byte[] pdf = appendixPdfService.render(templateDataBuilder.build(cr, project, signer, signDate));
        String key = StorageKeys.changeRequestAppendix(project.getId(), crId);
        upload(key, pdf, crId);

        cr.setAppendixFileKey(key);
        cr.setAppendixGeneratedAt(AppTime.nowUtc(clock));
        stateMachine.transition(cr, ProjectStep.CONFIRM_CONTRACT_GENERATING,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        changeRequestRepository.save(cr);
        projectActivityService.record(project, actor(actorId, project),
                ChangeRequestMapper.code(cr.getSeq()) + APPENDIX_GENERATED_ACTION);
        eventPublisher.publishEvent(NotificationEvents.crAppendixReady(cr, project));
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

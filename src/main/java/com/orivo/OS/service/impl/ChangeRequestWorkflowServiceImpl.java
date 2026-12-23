package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ChangeRequestInput;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ChangeRequestWorkflowService;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ChangeRequestWorkflowService}. Every action: {@link ChangeRequestGuard} first (CR row lock), then
 * the step guard, then the write, the activity and (reject only) the in-app notification event. Logs carry ids,
 * steps and codes only, never the rejection reason.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestWorkflowServiceImpl implements ChangeRequestWorkflowService {

    /** Steps at which the first price has not been sent yet: the only steps a CR can be rejected at. */
    static final Set<ProjectStep> REJECTABLE_STEPS =
            EnumSet.of(ProjectStep.REQUIREMENT_ANALYSIS, ProjectStep.CONFIRM_PRICE_ESTIMATING);

    private static final String REASON_FIELD = "reason";
    private static final String REASON_TOO_LONG = "must be at most 1000 characters";

    private final ChangeRequestGuard guard;
    private final ChangeRequestRepository changeRequestRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine stateMachine;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void startAnalysis(UUID crId, UUID adminId) {
        log.info("startAnalysis - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        stateMachine.transition(cr, ProjectStep.REQUIREMENT_ANALYSIS, ProjectStep.CONFIRM_PRICE_ESTIMATING);
        User admin = loadActor(adminId);
        changeRequestRepository.save(cr);
        projectActivityService.record(cr.getProject(), admin,
                ChangeRequestMapper.code(cr.getSeq()) + " analysis started");
        log.info("startAnalysis - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void reject(UUID crId, UUID adminId, String rawReason) {
        log.info("reject - start: cr={}", crId);
        String reason = normalizeReason(rawReason);
        ChangeRequest cr = guard.lockForAdmin(crId);
        if (!REJECTABLE_STEPS.contains(cr.getStep())) {
            log.warn("reject - rejected cr={}: step {}", crId, cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        User admin = loadActor(adminId);
        cr.setStatus(ChangeRequestStatus.REJECTED);
        cr.setRejectionReason(reason);
        cr.setRejectedBy(admin);
        cr.setRejectedAt(AppTime.nowUtc(clock));
        changeRequestRepository.save(cr);
        Project project = cr.getProject();
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + " rejected");
        // delivered to the owner after commit, in-app only (CR_REJECTED has no email)
        eventPublisher.publishEvent(NotificationEvents.crRejected(cr, project, admin.getId()));
        log.info("reject - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void withdraw(UUID crId, UUID ownerId) {
        log.info("withdraw - start: cr={}", crId);
        ChangeRequest cr = guard.lockForOwner(crId, ownerId);
        // no withdraw after signing (US-67: BUILD/HANDOVER, plus the deprecated CONFIRM_CONTRACT_SIGNED)
        if (cr.getStep().isSigned()) {
            log.warn("withdraw - rejected cr={}: appendix already signed", crId);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        cr.setStatus(ChangeRequestStatus.CANCELLED);
        cr.setCancelReason(WITHDRAWN_BY_CUSTOMER);
        cr.setCancelledAt(AppTime.nowUtc(clock));
        changeRequestRepository.save(cr);
        Project project = cr.getProject();
        // the guard checked that the caller is the project owner
        projectActivityService.record(project, project.getCustomer(),
                ChangeRequestMapper.code(cr.getSeq()) + " withdrawn by customer");
        log.info("withdraw - end: cr={}", crId);
    }

    /**
     * Normalizes line endings (CRLF/CR -> LF, BUG-091), drops NUL characters (not storable in Postgres), trims the
     * reason and checks it: not blank, at most {@value #REJECTION_REASON_MAX} code points. Shared by the CR and project
     * lifecycle actions.
     *
     * @param raw the reason as sent
     * @return the trimmed reason
     * @throws FieldValidationException {@code VALIDATION_ERROR} with {@code fieldErrors.reason}
     */
    static String normalizeReason(String raw) {
        String reason = raw == null ? null : ChangeRequestInput.normalizeLineEndings(raw).replace("\u0000", "").strip();
        if (reason == null || reason.isEmpty()) {
            throw new FieldValidationException(REASON_FIELD, ValidationRules.REQUIRED);
        }
        if (reason.codePointCount(0, reason.length()) > REJECTION_REASON_MAX) {
            throw new FieldValidationException(REASON_FIELD, REASON_TOO_LONG);
        }
        return reason;
    }

    private User loadActor(UUID userId) {
        if (userId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}

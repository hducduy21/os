package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.AppendixGenerationRequestedEvent;
import com.orivo.OS.dto.request.ChangeRequestPriceDecisionRequest;
import com.orivo.OS.dto.request.SetChangeRequestPriceRequest;
import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.dto.response.ChangeRequestPriceChangedData;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.PriceDecision;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PriceChangedException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ChangeRequestPriceRules;
import com.orivo.OS.service.ChangeRequestPriceService;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectMoney;
import com.orivo.OS.service.ProjectStateMachine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ChangeRequestPriceService}. The CR row lock taken by {@link ChangeRequestGuard} serialises the
 * admin's price send with the owner's decision. Logs carry ids and steps, never amounts.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestPriceServiceImpl implements ChangeRequestPriceService {

    /** Steps at which the admin may send or re-send the CR price. */
    static final Set<ProjectStep> PRICE_EDITABLE_STEPS = EnumSet.of(ProjectStep.CONFIRM_PRICE_ESTIMATING,
            ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION, ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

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
    public void setPrice(UUID crId, UUID adminId, SetChangeRequestPriceRequest request) {
        log.info("setPrice - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        ProjectStep previousStep = cr.getStep();
        if (previousStep != null && previousStep.isPriceLocked()) {
            log.warn("setPrice - rejected cr={}: price locked at step {}", crId, previousStep);
            throw new AppException(ErrorCode.PRICE_ALREADY_CONFIRMED);
        }
        if (!PRICE_EDITABLE_STEPS.contains(previousStep)) {
            log.warn("setPrice - rejected cr={}: step {}", crId, previousStep);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        ChangeRequestPriceRules.Terms terms = ChangeRequestPriceRules.validate(
                request == null ? null : request.getPrice(), request == null ? null : request.getDeposit(),
                cr.getCurrency());
        User admin = loadActor(adminId);

        BigDecimal previousPrice = cr.getPrice();
        BigDecimal previousDeposit = cr.getDeposit();
        boolean unchanged = ChangeRequestPriceRules.isUnchangedReSend(previousStep, previousPrice, previousDeposit,
                terms);
        boolean revision = cr.getPriceSentAt() != null;
        stateMachine.transition(cr, PRICE_EDITABLE_STEPS, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        cr.setPrice(terms.price());
        cr.setDeposit(terms.deposit());
        if (!revision) {
            cr.setPriceSentAt(AppTime.nowUtc(clock));
        }
        changeRequestRepository.save(cr);
        if (unchanged) {
            // SD §3.1: the owner already sees these terms; no activity, no notification (API still 200)
            log.info("setPrice - end: cr={} unchanged re-send, no event", crId);
            return;
        }
        Project project = cr.getProject();
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + " price sent");
        // delivered to the owner after commit, in-app only (CR_PRICE_ESTIMATED has no email)
        eventPublisher.publishEvent(NotificationEvents.crPriceEstimated(cr, project, revision, admin.getId()));
        log.info("setPrice - end: cr={} revision={}", crId, revision);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void decide(UUID crId, UUID ownerId, ChangeRequestPriceDecisionRequest request) {
        log.info("decide - start: cr={}", crId);
        PriceDecision decision = request == null ? null : request.getStatus();
        if (decision == null) {
            throw new AppException(ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
        }
        requireViewedTerms(request);
        ChangeRequest cr = guard.lockForOwner(crId, ownerId);
        if (cr.getStep() != ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION) {
            log.warn("decide - rejected cr={}: step {}", crId, cr.getStep());
            throw new AppException(ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);
        }
        if (!ChangeRequestPriceRules.sameAmount(cr.getPrice(), request.getPrice())
                || !ChangeRequestPriceRules.sameAmount(cr.getDeposit(), request.getDeposit())) {
            // SD §3.2: the admin re-sent the terms after the owner loaded them; nothing is written
            log.warn("decide - rejected cr={}: price changed since viewed", crId);
            throw new PriceChangedException(new ChangeRequestPriceChangedData(cr.getPrice(), cr.getDeposit(),
                    ProjectMoney.orDefault(cr.getCurrency())));
        }
        Project project = cr.getProject();
        String code = ChangeRequestMapper.code(cr.getSeq());
        boolean confirmed = decision == PriceDecision.CONFIRMED;
        if (confirmed) {
            stateMachine.transition(cr, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION,
                    ProjectStep.CONFIRM_PRICE_CONFIRMED);
            cr.setPriceConfirmedAt(AppTime.nowUtc(clock));
            // CONFIRM_PRICE_CONFIRMED is transient, as for the project (SD §3): straight to CONTRACT_GENERATING
            stateMachine.transition(cr, ProjectStep.CONFIRM_PRICE_CONFIRMED, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        } else {
            stateMachine.transition(cr, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION,
                    ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        }
        changeRequestRepository.save(cr);
        // the guard checked that the caller is the project owner
        projectActivityService.record(project, project.getCustomer(),
                code + (confirmed ? " price confirmed" : " re-estimate requested"));
        if (confirmed) {
            // the appendix is generated after commit (US-27); a failure never rolls back this confirmation
            eventPublisher.publishEvent(new AppendixGenerationRequestedEvent(cr.getId(), ownerId));
        }
        log.info("decide - end: cr={} decision={}", crId, decision);
    }

    private static void requireViewedTerms(ChangeRequestPriceDecisionRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (request.getPrice() == null) {
            errors.put("price", ValidationRules.REQUIRED);
        }
        if (request.getDeposit() == null) {
            errors.put("deposit", ValidationRules.REQUIRED);
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
    }

    private User loadActor(UUID userId) {
        if (userId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}

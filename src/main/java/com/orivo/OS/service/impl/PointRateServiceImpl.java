package com.orivo.OS.service.impl;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ContractModelRules;
import com.orivo.OS.service.MoneyFormatter;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.PointRateService;
import com.orivo.OS.service.PointRates;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectMoney;
import com.orivo.OS.service.ProjectRowLock;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.ProjectStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Implementation of {@link PointRateService}. Every check runs under the project row lock, so a new rate racing a
 * customer confirmation is either confirmed as seen or refused.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PointRateServiceImpl implements PointRateService {

    private final ProjectRowLock projectRowLock;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final ProjectStateMachine projectStateMachine;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void propose(UUID projectId, UUID adminId, BigDecimal rate) {
        log.info("propose - start: project={}", projectId);
        Project project = projectRowLock.lock(projectId);
        ProjectStatusPolicy.requireActive(project);
        ContractModelRules.requireContinuous(project);
        BudgetCurrency currency = ProjectMoney.currencyOf(project);
        BigDecimal newRate = PointRates.validate(rate, currency);
        if (project.getStep().isPriceLocked()) {
            throw new AppException(ErrorCode.PRICE_ALREADY_CONFIRMED);
        }
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        BigDecimal previousRate = project.getPointRate();
        boolean revision = previousRate != null;
        boolean unchangedReSend = project.getStep() == ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION
                && revision && previousRate.compareTo(newRate) == 0;
        projectStateMachine.transition(project, ProjectServiceImpl.PRICE_EDITABLE_STEPS,
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        if (unchangedReSend) {
            log.info("propose - end: project={} unchanged, nobody notified", projectId);
            return;
        }
        project.setPointRate(newRate);
        Project saved = projectRepository.save(project);
        projectActivityService.record(saved, admin, (revision ? "Revised the rate to " : "Proposed a rate of ")
                + MoneyFormatter.formatWithCode(newRate, currency) + " per story point");
        eventPublisher.publishEvent(NotificationEvents.pointRateProposed(saved, revision, adminId));
        log.info("propose - end: project={}", projectId);
    }
}

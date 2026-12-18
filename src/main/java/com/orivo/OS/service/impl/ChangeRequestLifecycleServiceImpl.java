package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ChangeRequestLifecycleService;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.InvoiceTerms;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Default {@link ChangeRequestLifecycleService} (US-65, SD-epic-4 §15). Every action: {@link ChangeRequestGuard}
 * first (CR row lock; closed CR -> {@code CHANGE_REQUEST_CLOSED}, so a double submit of "complete" never issues a
 * second balance invoice), then the step guard, then the write, the activity and the in-app notification event.
 * Logs carry ids, steps and codes only, never the cancel reason.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestLifecycleServiceImpl implements ChangeRequestLifecycleService {

    /** Steps at which an admin may cancel a CR (after the appendix signature). */
    static final Set<ProjectStep> CANCELLABLE_STEPS = EnumSet.of(ProjectStep.BUILD, ProjectStep.HANDOVER);

    private final ChangeRequestGuard guard;
    private final ChangeRequestRepository changeRequestRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberAllocator invoiceNumberAllocator;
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
    public void advance(UUID crId, UUID adminId) {
        log.info("advance - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        stateMachine.advanceBuild(cr);
        User admin = loadActor(adminId);
        changeRequestRepository.save(cr);
        Project project = cr.getProject();
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + " moved to handover");
        eventPublisher.publishEvent(NotificationEvents.crHandover(cr, project, admin.getId()));
        log.info("advance - end: cr={} step={}", crId, cr.getStep());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void complete(UUID crId, UUID adminId) {
        log.info("complete - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        if (cr.getStep() != ProjectStep.HANDOVER) {
            log.warn("complete - rejected cr={}: step {}", crId, cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        User admin = loadActor(adminId);
        cr.setStatus(ChangeRequestStatus.COMPLETED);
        cr.setCompletedAt(AppTime.nowUtc(clock));
        changeRequestRepository.save(cr);
        Project project = cr.getProject();
        createBalanceInvoice(cr, project);
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + " completed");
        eventPublisher.publishEvent(NotificationEvents.crCompleted(cr, project, admin.getId()));
        log.info("complete - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void cancel(UUID crId, UUID adminId, String rawReason) {
        log.info("cancel - start: cr={}", crId);
        // same rules as the rejection reason (strip, required, <= 1000 code points), checked before the lock
        String reason = ChangeRequestWorkflowServiceImpl.normalizeReason(rawReason);
        ChangeRequest cr = guard.lockForAdmin(crId);
        if (!CANCELLABLE_STEPS.contains(cr.getStep())) {
            log.warn("cancel - rejected cr={}: step {}", crId, cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        User admin = loadActor(adminId);
        cr.setStatus(ChangeRequestStatus.CANCELLED);
        cr.setCancelReason(reason);
        cr.setCancelledAt(AppTime.nowUtc(clock));
        cr.setCancelledBy(admin);
        changeRequestRepository.save(cr);
        Project project = cr.getProject();
        // existing invoices (deposit, paid or not) are kept as they are
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + " cancelled by Orivo");
        eventPublisher.publishEvent(NotificationEvents.crCancelled(cr, project, admin.getId()));
        log.info("cancel - end: cr={}", crId);
    }

    /**
     * Balance of a CR = price - deposit (null price/deposit count as 0), HALF_UP 2 decimals.
     *
     * @param cr the CR
     * @return the balance (may be zero or negative on inconsistent data)
     */
    static BigDecimal balanceOf(ChangeRequest cr) {
        BigDecimal price = cr.getPrice() == null ? BigDecimal.ZERO : cr.getPrice();
        BigDecimal deposit = cr.getDeposit() == null ? BigDecimal.ZERO : cr.getDeposit();
        return price.subtract(deposit).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Issues the CR balance invoice (balance > 0 only, SD-epic-4 §15.1): amount = price - deposit (CR currency =
     * project currency snapshot), PENDING, due {@link InvoiceTerms#BALANCE_DUE_DAYS} days from now, number from
     * {@link InvoiceNumberAllocator} (joins this tx). Publishes {@code INVOICE_CREATED} (in-app only: CR invoice).
     */
    private void createBalanceInvoice(ChangeRequest cr, Project project) {
        BigDecimal balance = balanceOf(cr);
        if (balance.signum() <= 0) {
            log.info("createBalanceInvoice - cr={} has no balance, no invoice", cr.getId());
            return;
        }
        // defensive: the status guard already makes this unreachable; uk_invoices_cr_balance is the DB safety net
        if (invoiceRepository.findFirstByChangeRequestIdAndKind(cr.getId(), InvoiceKind.FINAL_BALANCE).isPresent()) {
            log.warn("createBalanceInvoice - cr={} already has a FINAL_BALANCE invoice, none created", cr.getId());
            return;
        }
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumberAllocator.next())
                .project(project)
                .changeRequest(cr)
                .kind(InvoiceKind.FINAL_BALANCE)
                .amount(balance)
                .status(InvoiceStatus.PENDING)
                .dueAt(AppTime.nowUtc(clock).plusDays(InvoiceTerms.BALANCE_DUE_DAYS))
                .build();
        invoiceRepository.save(invoice);
        eventPublisher.publishEvent(NotificationEvents.invoiceCreated(invoice, project));
        log.info("createBalanceInvoice - cr={} invoice={}", cr.getId(), invoice.getId());
    }

    private User loadActor(UUID userId) {
        if (userId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}

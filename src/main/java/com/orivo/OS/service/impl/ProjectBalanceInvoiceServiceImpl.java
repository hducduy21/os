package com.orivo.OS.service.impl;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ContractModelRules;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.InvoiceTerms;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectBalance;
import com.orivo.OS.service.ProjectBalanceInvoiceService;
import com.orivo.OS.service.ProjectRowLock;
import com.orivo.OS.service.ProjectStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

/**
 * Implementation of {@link ProjectBalanceInvoiceService}. The existence check runs under the project row lock;
 * {@code uk_invoices_project_balance} (073) is the database safety net.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectBalanceInvoiceServiceImpl implements ProjectBalanceInvoiceService {

    private final ProjectRowLock projectRowLock;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberAllocator invoiceNumberAllocator;
    private final UserRepository userRepository;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void issueAtHandover(Project project) {
        log.info("issueAtHandover - start: project={}", project.getId());
        ProjectBalance balance = balanceOf(project);
        if (balance.issued() || !balance.isDue()) {
            log.info("issueAtHandover - end: project={} no invoice, issued={} priced={}", project.getId(),
                    balance.issued(), balance.amount() != null);
            return;
        }
        createInvoice(project, balance.amount());
        log.info("issueAtHandover - end: project={}", project.getId());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void issue(UUID projectId, UUID adminId) {
        log.info("issue - start: project={}", projectId);
        Project project = projectRowLock.lock(projectId);
        ProjectStatusPolicy.requireActive(project);
        ContractModelRules.requireFixedPrice(project);
        if (project.getStep() != ProjectStep.HANDOVER) {
            log.warn("issue - rejected project={}: step {}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        ProjectBalance balance = balanceOf(project);
        if (balance.issued()) {
            throw new AppException(ErrorCode.BALANCE_INVOICE_EXISTS);
        }
        if (balance.amount() == null) {
            throw new AppException(ErrorCode.PROJECT_PRICE_MISSING);
        }
        if (!balance.isDue()) {
            throw new AppException(ErrorCode.NO_BALANCE_DUE);
        }
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        Invoice invoice = createInvoice(project, balance.amount());
        projectActivityService.record(project, admin, "Balance invoice " + invoice.getInvoiceNumber() + " issued");
        log.info("issue - end: project={}", projectId);
    }

    private ProjectBalance balanceOf(Project project) {
        return ProjectBalance.of(project.getPrice(),
                invoiceRepository.findByProjectIdAndChangeRequestIsNull(project.getId()));
    }

    /**
     * Saves the PENDING invoice, due {@link InvoiceTerms#PROJECT_BALANCE_DUE_DAYS} days from now, and publishes
     * {@code INVOICE_CREATED} (delivered to the owner after commit).
     */
    private Invoice createInvoice(Project project, BigDecimal amount) {
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumberAllocator.next())
                .project(project)
                .kind(InvoiceKind.FINAL_BALANCE)
                .amount(amount)
                .status(InvoiceStatus.PENDING)
                .dueAt(AppTime.nowUtc(clock).plusDays(InvoiceTerms.PROJECT_BALANCE_DUE_DAYS))
                .build();
        invoiceRepository.save(invoice);
        eventPublisher.publishEvent(NotificationEvents.invoiceCreated(invoice, project));
        log.info("createInvoice - project={} invoice={}", project.getId(), invoice.getId());
        return invoice;
    }
}

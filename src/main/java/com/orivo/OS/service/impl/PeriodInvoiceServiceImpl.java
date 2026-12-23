package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.dto.request.PeriodInvoiceRequest;
import com.orivo.OS.dto.response.PeriodOverlapData;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.PeriodOverlapException;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ContractModelRules;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.InvoiceTerms;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.PeriodInvoiceInput;
import com.orivo.OS.service.PeriodInvoiceService;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectRowLock;
import com.orivo.OS.service.ProjectStatusPolicy;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link PeriodInvoiceService}. Every check runs under the project row lock, which payments take too,
 * so parallel submits create one invoice and a payment racing a void has one winner. {@code uk_invoices_request_id}
 * (077) is the safety net for one id sent to two projects at once.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PeriodInvoiceServiceImpl implements PeriodInvoiceService {

    private final ProjectRowLock projectRowLock;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberAllocator invoiceNumberAllocator;
    private final UserRepository userRepository;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public UUID create(UUID projectId, UUID adminId, PeriodInvoiceRequest request) {
        log.info("create - start: project={}", projectId);
        PeriodInvoiceInput input = PeriodInvoiceInput.from(request);
        Project project = projectRowLock.lock(projectId);
        // before the status: a retry after a pause still gets the invoice it created
        Optional<Invoice> existing = invoiceRepository.findByRequestId(input.requestId());
        if (existing.isPresent()) {
            return existingInvoiceId(existing.get(), projectId);
        }
        ProjectStatusPolicy.requireActive(project);
        ContractModelRules.requireContinuous(project);
        if (project.getStep() != ProjectStep.BUILD) {
            log.warn("create - rejected project={}: step {}", projectId, project.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        if (!input.acceptOverlap()) {
            requireNoOverlap(projectId, input);
        }
        User admin = loadAdmin(adminId);

        Invoice invoice = invoiceRepository.save(Invoice.builder()
                .invoiceNumber(invoiceNumberAllocator.next())
                .project(project)
                .kind(InvoiceKind.PERIOD)
                // exact: the stored rate already has the decimals of the currency (PointRates)
                .amount(project.getPointRate().multiply(BigDecimal.valueOf(input.storyPoints())))
                .status(InvoiceStatus.PENDING)
                .dueAt(AppTime.nowUtc(clock).plusDays(InvoiceTerms.PERIOD_DUE_DAYS))
                .periodStart(input.periodStart())
                .periodEnd(input.periodEnd())
                .storyPoints(input.storyPoints())
                .pointRate(project.getPointRate())
                .note(input.note())
                .requestId(input.requestId())
                .build());
        projectActivityService.record(project, admin, "Period invoice " + invoice.getInvoiceNumber() + " issued for "
                + input.storyPoints() + " story points");
        eventPublisher.publishEvent(NotificationEvents.invoiceCreated(invoice, project));
        log.info("create - end: project={} invoice={}", projectId, invoice.getId());
        return invoice.getId();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void voidInvoice(UUID invoiceId, UUID adminId, String rawReason) {
        log.info("voidInvoice - start: invoice={}", invoiceId);
        String reason = ChangeRequestWorkflowServiceImpl.normalizeReason(rawReason);
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND));
        Project project = projectRowLock.lock(invoice.getProject().getId());
        entityManager.refresh(invoice);
        requireVoidable(invoice);
        User admin = loadAdmin(adminId);

        invoice.setStatus(InvoiceStatus.CANCELLED);
        invoice.setCancelledAt(AppTime.nowUtc(clock));
        invoice.setCancelReason(reason);
        invoiceRepository.save(invoice);
        projectActivityService.record(project, admin, "Invoice " + invoice.getInvoiceNumber() + " voided");
        eventPublisher.publishEvent(NotificationEvents.invoiceVoided(invoice, project, reason, admin.getId()));
        // the link fields are kept so that a late webhook still finds the invoice
        if (InvoiceServiceImpl.hasOpenPayosLink(invoice)) {
            eventPublisher.publishEvent(new PayosLinkClosedEvent(invoice.getId(), invoice.getPayosOrderCode(),
                    PayosLinkClosedEvent.INVOICE_VOIDED));
        }
        log.info("voidInvoice - end: invoice={}", invoiceId);
    }

    private static UUID existingInvoiceId(Invoice invoice, UUID projectId) {
        if (!projectId.equals(invoice.getProject().getId())) {
            log.warn("create - rejected project={}: request id used on another project", projectId);
            throw new AppException(ErrorCode.DATA_CONFLICT);
        }
        log.info("create - end: project={} already created, invoice={}", projectId, invoice.getId());
        return invoice.getId();
    }

    private void requireNoOverlap(UUID projectId, PeriodInvoiceInput input) {
        List<PeriodOverlapData.OverlappingInvoice> overlapping = invoiceRepository
                .findOverlappingPeriodInvoices(projectId, input.periodStart(), input.periodEnd()).stream()
                .map(other -> new PeriodOverlapData.OverlappingInvoice(other.getInvoiceNumber(),
                        other.getPeriodStart(), other.getPeriodEnd()))
                .toList();
        if (!overlapping.isEmpty()) {
            throw new PeriodOverlapException(new PeriodOverlapData(overlapping));
        }
    }

    /** Requires a PENDING period invoice, read under the project lock. */
    private static void requireVoidable(Invoice invoice) {
        if (invoice.getKind() != InvoiceKind.PERIOD) {
            throw new AppException(ErrorCode.INVOICE_NOT_VOIDABLE);
        }
        switch (invoice.getStatus()) {
            case PAID -> throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
            case CANCELLED -> throw new AppException(ErrorCode.INVOICE_CANCELLED);
            case AWAITING_CONFIRMATION -> throw new AppException(ErrorCode.TRANSFER_AWAITING_CONFIRMATION);
            default -> { }
        }
    }

    private User loadAdmin(UUID adminId) {
        return userRepository.findById(adminId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}

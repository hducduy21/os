package com.fis.OS.service.impl;

import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.InvoiceKind;
import com.fis.OS.entity.enums.InvoiceStatus;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.InvoiceService;
import com.fis.OS.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Implementation of {@link InvoiceService} for invoice management and payment processing.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InvoiceServiceImpl implements InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final ProjectRepository projectRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    /**
     * Returns all invoices belonging to the currently authenticated customer.
     *
     * @return list of invoice responses
     */
    @Override
    public List<InvoiceResponse> getMyInvoices() {
        log.info("getMyInvoices - start");
        User user = getCurrentUser();
        List<InvoiceResponse> result = invoiceRepository
                .findByProjectCustomerOrderByCreatedAtDesc(user)
                .stream()
                .map(this::toResponse)
                .toList();
        log.info("getMyInvoices - end");
        return result;
    }

    /**
     * Returns aggregated invoice statistics for the currently authenticated customer.
     *
     * @return invoice statistics response
     */
    @Override
    public InvoiceStatsResponse getMyInvoiceStats() {
        log.info("getMyInvoiceStats - start");
        User user = getCurrentUser();
        List<Invoice> invoices = invoiceRepository.findByProjectCustomer(user);
        BigDecimal totalPaid = invoices.stream()
                .filter(i -> i.getStatus() == InvoiceStatus.PAID)
                .map(Invoice::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Invoice> upcoming = invoices.stream()
                .filter(i -> i.getStatus() != InvoiceStatus.PAID)
                .toList();
        BigDecimal upcomingAmount = upcoming.stream()
                .map(Invoice::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        InvoiceStatsResponse response = InvoiceStatsResponse.builder()
                .totalPaid(totalPaid)
                .upcomingAmount(upcomingAmount)
                .totalInvoices(invoices.size())
                .upcomingCount(upcoming.size())
                .build();
        log.info("getMyInvoiceStats - end");
        return response;
    }

    /**
     * Marks an invoice as paid by the currently authenticated customer.
     *
     * @param invoiceId the invoice ID
     * @param request   payment details including the payment method
     * @return the updated invoice response
     */
    @Override
    @Transactional
    public InvoiceResponse payInvoice(UUID invoiceId, PayInvoiceRequest request) {
        log.info("payInvoice - start");
        User user = getCurrentUser();
        Invoice invoice = findInvoiceById(invoiceId);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(request.getPaymentMethod());
        invoice.setPaidAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(invoice);

        Project project = invoice.getProject();
        project.setPaid(project.getPaid().add(invoice.getAmount()));
        if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
            project.setStatus(ProjectStatus.COMPLETED);
        }
        projectRepository.save(project);

        logActivity(project, user, "Invoice " + invoice.getInvoiceNumber() + " paid");

        notificationService.createNotification(
                user,
                "Payment received",
                "Your payment of $" + invoice.getAmount() + " for " + project.getName() + " has been received.",
                NotificationKind.PAYMENT,
                project.getName()
        );

        log.info("payInvoice - end");
        return toResponse(saved);
    }

    /**
     * Returns all invoices across all customers (admin only).
     *
     * @return list of all invoice responses
     */
    @Override
    public List<InvoiceResponse> getAllInvoices() {
        log.info("getAllInvoices - start");
        List<InvoiceResponse> result = invoiceRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
        log.info("getAllInvoices - end");
        return result;
    }

    /**
     * Admin confirms receipt of payment for a given invoice.
     *
     * @param invoiceId the invoice ID
     * @return the updated invoice response
     */
    @Override
    @Transactional
    public InvoiceResponse confirmPayment(UUID invoiceId) {
        log.info("confirmPayment - start");
        User admin = getCurrentUser();
        Invoice invoice = findInvoiceById(invoiceId);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(invoice);

        Project project = invoice.getProject();
        project.setPaid(project.getPaid().add(invoice.getAmount()));
        if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
            project.setStatus(ProjectStatus.COMPLETED);
        }
        projectRepository.save(project);

        logActivity(project, admin, "Payment confirmed for invoice " + invoice.getInvoiceNumber());

        notificationService.createNotification(
                project.getCustomer(),
                "Payment confirmed",
                "Your payment of $" + invoice.getAmount() + " for " + project.getName() + " has been confirmed.",
                NotificationKind.PAYMENT,
                project.getName()
        );

        log.info("confirmPayment - end");
        return toResponse(saved);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private Invoice findInvoiceById(UUID id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND));
    }

    private void logActivity(Project project, User actor, String action) {
        ProjectActivity activity = ProjectActivity.builder()
                .project(project)
                .actor(actor)
                .action(action)
                .build();
        projectActivityRepository.save(activity);
    }

    private InvoiceResponse toResponse(Invoice invoice) {
        Project project = invoice.getProject();
        return InvoiceResponse.builder()
                .id(invoice.getId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .projectName(project.getName())
                .projectCode(project.getCode())
                .customerName(project.getCustomer().getFullName())
                .kind(invoice.getKind())
                .amount(invoice.getAmount())
                .status(invoice.getStatus())
                .paymentMethod(invoice.getPaymentMethod())
                .paidAt(invoice.getPaidAt())
                .dueAt(invoice.getDueAt())
                .createdAt(invoice.getCreatedAt())
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}

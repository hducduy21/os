package com.fis.OS.service.impl;

import com.fis.OS.config.PayOsProperties;
import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceCurrencyTotalsResponse;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.dto.response.PayOsPaymentResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.BudgetCurrency;
import com.fis.OS.entity.enums.InvoiceKind;
import com.fis.OS.entity.enums.InvoiceStatus;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.CurrencyTotals;
import com.fis.OS.service.InvoiceService;
import com.fis.OS.service.MoneyFormatter;
import com.fis.OS.service.NotificationService;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectMoney;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.payos.PayOS;
import vn.payos.exception.PayOSException;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.webhooks.WebhookData;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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
    private final ProjectActivityService projectActivityService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final PayOS payOsClient;
    private final PayOsProperties payOsProperties;
    private final EntityManager entityManager;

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
        Map<BudgetCurrency, InvoiceCurrencyTotalsResponse> byCurrency = CurrencyTotals.mapGroups(
                CurrencyTotals.groupByCurrency(invoices, i -> i.getProject().getBudgetCurrency()),
                group -> InvoiceCurrencyTotalsResponse.builder()
                        .totalPaid(CurrencyTotals.sum(group, i -> i.getStatus() == InvoiceStatus.PAID, Invoice::getAmount))
                        .upcomingAmount(CurrencyTotals.sum(group, i -> i.getStatus() != InvoiceStatus.PAID, Invoice::getAmount))
                        .build());
        InvoiceCurrencyTotalsResponse vnd = byCurrency.get(BudgetCurrency.VND);
        int upcomingCount = (int) invoices.stream()
                .filter(i -> i.getStatus() != InvoiceStatus.PAID)
                .count();
        InvoiceStatsResponse response = InvoiceStatsResponse.builder()
                .totalPaid(vnd != null ? vnd.getTotalPaid() : BigDecimal.ZERO)
                .upcomingAmount(vnd != null ? vnd.getUpcomingAmount() : BigDecimal.ZERO)
                .byCurrency(byCurrency)
                .totalInvoices(invoices.size())
                .upcomingCount(upcomingCount)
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
        Project project = lockProjectAndReload(invoice);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(request.getPaymentMethod());
        invoice.setPaidAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(invoice);

        project.setPaid(project.getPaid().add(invoice.getAmount()));
        if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
            project.setStatus(ProjectStatus.COMPLETED);
        }
        projectRepository.save(project);

        projectActivityService.record(project, user, "Invoice " + invoice.getInvoiceNumber() + " paid");

        notificationService.createNotification(
                user,
                "Payment received",
                "Your payment of " + MoneyFormatter.formatWithCode(invoice.getAmount(), project.getBudgetCurrency())
                        + " for " + project.getName() + " has been received.",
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
        Project project = lockProjectAndReload(invoice);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(invoice);

        project.setPaid(project.getPaid().add(invoice.getAmount()));
        if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
            project.setStatus(ProjectStatus.COMPLETED);
        }
        projectRepository.save(project);

        projectActivityService.record(project, admin, "Payment confirmed for invoice " + invoice.getInvoiceNumber());

        notificationService.createNotification(
                project.getCustomer(),
                "Payment confirmed",
                "Your payment of " + MoneyFormatter.formatWithCode(invoice.getAmount(), project.getBudgetCurrency())
                        + " for " + project.getName() + " has been confirmed.",
                NotificationKind.PAYMENT,
                project.getName()
        );

        log.info("confirmPayment - end");
        return toResponse(saved);
    }

    /**
     * Creates (or reuses a still-valid) PayOS QR payment link for the given invoice, so the
     * currently authenticated customer can scan it to pay.
     *
     * @param invoiceId the invoice ID
     * @return the PayOS payment link details, including the QR content to render
     */
    @Override
    @Transactional
    public PayOsPaymentResponse createPayosPayment(UUID invoiceId) {
        log.info("createPayosPayment - start");
        Invoice invoice = findInvoiceById(invoiceId);
        // PayOS settles VND only (US-32): reject other currencies before any PayOS call or stored link is used
        if (ProjectMoney.currencyOf(invoice.getProject()) != BudgetCurrency.VND) {
            throw new AppException(ErrorCode.PAYMENT_CURRENCY_NOT_SUPPORTED);
        }
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }

        if (invoice.getPayosOrderCode() != null
                && invoice.getPayosExpiredAt() != null
                && invoice.getPayosExpiredAt().isAfter(LocalDateTime.now())) {
            log.info("createPayosPayment - end: reusing existing payment link");
            return toPayosResponse(invoice);
        }

        long orderCode = System.currentTimeMillis();
        long amount = invoice.getAmount().setScale(0, RoundingMode.HALF_UP).longValueExact();
        User customer = invoice.getProject().getCustomer();

        CreatePaymentLinkRequest request = CreatePaymentLinkRequest.builder()
                .orderCode(orderCode)
                .amount(amount)
                .description(invoice.getInvoiceNumber())
                .returnUrl(payOsProperties.getReturnUrl())
                .cancelUrl(payOsProperties.getCancelUrl())
                .buyerName(customer.getFullName())
                .buyerEmail(customer.getEmail())
                .build();

        CreatePaymentLinkResponse response;
        try {
            response = payOsClient.paymentRequests().create(request);
        } catch (PayOSException e) {
            log.error("createPayosPayment - PayOS request failed: {}", e.getMessage());
            throw new AppException(ErrorCode.PAYOS_REQUEST_FAILED);
        }

        invoice.setPayosOrderCode(response.getOrderCode());
        invoice.setPayosPaymentLinkId(response.getPaymentLinkId());
        invoice.setPayosCheckoutUrl(response.getCheckoutUrl());
        invoice.setPayosQrCode(response.getQrCode());
        invoice.setPayosExpiredAt(response.getExpiredAt() != null
                ? LocalDateTime.ofInstant(Instant.ofEpochSecond(response.getExpiredAt()), ZoneId.systemDefault())
                : null);
        Invoice saved = invoiceRepository.save(invoice);

        log.info("createPayosPayment - end");
        return toPayosResponse(saved);
    }

    /**
     * Verifies and processes a PayOS webhook callback, marking the matching invoice as paid.
     *
     * @param payload the raw webhook payload as sent by PayOS
     */
    @Override
    @Transactional
    public void handlePayosWebhook(Map<String, Object> payload) {
        log.info("handlePayosWebhook - start");
        WebhookData data;
        try {
            data = payOsClient.webhooks().verify(payload);
        } catch (PayOSException e) {
            log.warn("handlePayosWebhook - invalid webhook signature: {}", e.getMessage());
            throw new AppException(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
        }

        Invoice invoice = invoiceRepository.findByPayosOrderCode(data.getOrderCode()).orElse(null);
        if (invoice == null) {
            log.info("handlePayosWebhook - end: no invoice for orderCode={}", data.getOrderCode());
            return;
        }
        Project project = lockProjectAndReload(invoice);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            log.info("handlePayosWebhook - end: invoice {} already paid", invoice.getInvoiceNumber());
            return;
        }

        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod("PAYOS_QR");
        invoice.setPaidAt(LocalDateTime.now());
        invoiceRepository.save(invoice);

        project.setPaid(project.getPaid().add(invoice.getAmount()));
        if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
            project.setStatus(ProjectStatus.COMPLETED);
        }
        projectRepository.save(project);

        User customer = project.getCustomer();
        projectActivityService.record(project, customer, "Invoice " + invoice.getInvoiceNumber() + " paid via PayOS QR");

        notificationService.createNotification(
                customer,
                "Payment received",
                "Your payment of " + MoneyFormatter.formatWithCode(invoice.getAmount(), project.getBudgetCurrency())
                        + " for " + project.getName() + " has been received.",
                NotificationKind.PAYMENT,
                project.getName()
        );

        log.info("handlePayosWebhook - end");
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private Invoice findInvoiceById(UUID id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND));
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
                .currency(ProjectMoney.currencyOf(project))
                .status(invoice.getStatus())
                .paymentMethod(invoice.getPaymentMethod())
                .paidAt(invoice.getPaidAt())
                .dueAt(invoice.getDueAt())
                .createdAt(invoice.getCreatedAt())
                .build();
    }

    private PayOsPaymentResponse toPayosResponse(Invoice invoice) {
        return PayOsPaymentResponse.builder()
                .invoiceId(invoice.getId())
                .orderCode(invoice.getPayosOrderCode())
                .amount(invoice.getAmount())
                .checkoutUrl(invoice.getPayosCheckoutUrl())
                .qrCode(invoice.getPayosQrCode())
                .expiredAt(invoice.getPayosExpiredAt())
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    /**
     * Takes the row lock of the invoice's project and reloads both the project and the invoice. Payment
     * writes the whole project row (incl. step/price), so a stale copy would overwrite a concurrent price
     * confirmation or re-price (BUG-025); the reloaded invoice status also stops a double payment.
     * Lock order is always project first.
     *
     * @param invoice the invoice being paid
     * @return the locked, fresh project
     */
    private Project lockProjectAndReload(Invoice invoice) {
        Project project = invoice.getProject();
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(invoice);
        return project;
    }
}

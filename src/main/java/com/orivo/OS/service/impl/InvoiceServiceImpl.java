package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.config.PayOsProperties;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.event.InvoiceMarkedPaidEvent;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.dto.response.InvoiceCurrencyTotalsResponse;
import com.orivo.OS.dto.response.InvoicePeriodResponse;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.InvoiceSettlement;
import com.orivo.OS.dto.response.InvoiceStatsResponse;
import com.orivo.OS.dto.response.PayOsPaymentResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.CurrencyTotals;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.PaymentConversion;
import com.orivo.OS.service.PaymentMethods;
import com.orivo.OS.service.PaymentQuote;
import com.orivo.OS.service.PayosWebhookGuard;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectMoney;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.payos.PayOS;
import vn.payos.exception.PayOSException;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.webhooks.WebhookData;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    /** Activity suffix of a payment that needs a manual refund (US-125, US-134). */
    private static final String AFTER_CANCEL_ACTIVITY = " after the invoice was cancelled";

    private final InvoiceRepository invoiceRepository;
    private final ProjectRepository projectRepository;
    private final ProjectActivityService projectActivityService;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PayOS payOsClient;
    private final PayOsProperties payOsProperties;
    private final PaymentProperties paymentProperties;
    private final EntityManager entityManager;
    private final SwiftSettingsRepository swiftSettingsRepository;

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
                        .upcomingAmount(CurrencyTotals.sum(group, i -> i.getStatus().isUnpaid(), Invoice::getAmount))
                        .build());
        InvoiceCurrencyTotalsResponse vnd = byCurrency.get(BudgetCurrency.VND);
        int upcomingCount = (int) invoices.stream()
                .filter(i -> i.getStatus().isUnpaid())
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
     * Returns the invoices of all customers (admin only).
     *
     * @param status only invoices with this status; null = all
     * @return list of invoice responses
     */
    @Override
    public List<InvoiceResponse> getAllInvoices(InvoiceStatus status) {
        log.info("getAllInvoices - start");
        List<Invoice> invoices = status == null ? invoiceRepository.findAll() : invoiceRepository.findByStatus(status);
        List<InvoiceResponse> result = invoices.stream()
                .map(this::toResponse)
                .toList();
        log.info("getAllInvoices - end");
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InvoiceResponse getInvoiceById(UUID invoiceId) {
        log.info("getInvoiceById - start: invoice={}", invoiceId);
        InvoiceResponse result = toResponse(findInvoiceById(invoiceId));
        log.info("getInvoiceById - end: invoice={}", invoiceId);
        return result;
    }

    /**
     * Admin marks an invoice as paid for a payment made outside the app (US-68, SD-epic-6 §7.2): PAID, {@code paidAt},
     * {@code paymentMethod = MANUAL} with the invoice currency and amount (US-131), payment applied to the project,
     * activity and {@code PAYMENT_RECEIVED}; when the invoice still has an open PayOS link,
     * {@link InvoiceMarkedPaidEvent} cancels it after commit (best effort). An invoice with a reported transfer
     * (US-133) keeps the claimed method, currency, amount and rate; everything else is the same.
     * PAID -> {@code PAYMENT_ALREADY_PROCESSED}, CANCELLED -> {@code INVOICE_CANCELLED} (US-125), unless a transfer was
     * reported before the cancel (US-134): then PAID with {@code cancelledAt} kept (refund needed) and only the admins
     * are notified, the acting one included.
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
        boolean paidAfterCancel = isCancelledWithReportedTransfer(invoice);
        if (!paidAfterCancel) {
            requirePayable(invoice);
        }
        boolean transferReported = paidAfterCancel || invoice.getStatus() == InvoiceStatus.AWAITING_CONFIRMATION;
        if (!transferReported) {
            invoice.setPaymentMethod(PaymentMethods.MANUAL);
            storePayment(invoice, ProjectMoney.currencyOf(project), invoice.getAmount(), null);
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(AppTime.nowUtc());
        Invoice saved = invoiceRepository.save(invoice);

        applyPayment(invoice, project);
        projectRepository.save(project);

        projectActivityService.record(project, admin, (transferReported
                ? "SWIFT transfer confirmed for invoice "
                : "Payment marked as paid outside the app for invoice ") + invoiceLabel(invoice)
                + (paidAfterCancel ? AFTER_CANCEL_ACTIVITY : ""));

        // delivered after commit (preferences, dedup per invoice); the confirming admin is the actor (US-45)
        if (paidAfterCancel) {
            log.warn("confirmPayment - transfer confirmed on cancelled invoice {}, manual refund needed",
                    invoice.getInvoiceNumber());
            eventPublisher.publishEvent(NotificationEvents.paymentAfterCancel(saved, project));
        } else {
            eventPublisher.publishEvent(NotificationEvents.paymentReceived(saved, project, admin.getId()));
        }
        if (hasOpenPayosLink(saved)) {
            eventPublisher.publishEvent(new InvoiceMarkedPaidEvent(saved.getId(), saved.getPayosOrderCode()));
        }

        log.info("confirmPayment - end");
        return toResponse(saved);
    }

    /**
     * Creates (or reuses a still-valid) PayOS QR payment link for the given invoice, so the
     * currently authenticated customer can scan it to pay. Runs under the project lock, so no link can be created
     * after a concurrent cancel (US-125, SD-epic-13 §3.5); a replaced open link is cancelled after commit.
     * Checks in order (US-131, SD-epic-15): invoice state, project country, currency, PayOS amount limits. A stored
     * link is reused only when its amount is still the amount to pay, so a changed rate leads to a new link.
     *
     * @param invoiceId the invoice ID
     * @return the PayOS payment link details, including the QR content to render
     */
    @Override
    @Transactional
    public PayOsPaymentResponse createPayosPayment(UUID invoiceId) {
        log.info("createPayosPayment - start");
        Invoice invoice = findInvoiceById(invoiceId);
        Project project = lockProjectAndReload(invoice);
        requirePayable(invoice);
        if (invoice.getStatus() == InvoiceStatus.AWAITING_CONFIRMATION) {
            throw new AppException(ErrorCode.TRANSFER_AWAITING_CONFIRMATION);
        }
        PaymentQuote quote = requirePayosQuote(invoice, project);
        long amount = quote.amount().longValueExact();

        if (invoice.getPayosOrderCode() != null
                && invoice.getPayosExpiredAt() != null
                && invoice.getPayosExpiredAt().isAfter(AppTime.nowUtc())
                && PayosWebhookGuard.amountMatches(amount, payosLinkAmount(invoice))) {
            log.info("createPayosPayment - end: reusing existing payment link");
            return toPayosResponse(invoice);
        }

        long orderCode = System.currentTimeMillis();
        User customer = project.getCustomer();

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

        if (hasOpenPayosLink(invoice)) {
            eventPublisher.publishEvent(new PayosLinkClosedEvent(invoice.getId(), invoice.getPayosOrderCode(),
                    PayosLinkClosedEvent.LINK_REPLACED));
        }
        invoice.setPayosOrderCode(response.getOrderCode());
        invoice.setPayosAmount(amount);
        invoice.setPayosExchangeRate(quote.exchangeRate());
        invoice.setPayosPaymentLinkId(response.getPaymentLinkId());
        invoice.setPayosCheckoutUrl(response.getCheckoutUrl());
        invoice.setPayosQrCode(response.getQrCode());
        invoice.setPayosExpiredAt(response.getExpiredAt() != null
                ? AppTime.fromInstant(Instant.ofEpochSecond(response.getExpiredAt()))
                : null);
        Invoice saved = invoiceRepository.save(invoice);

        log.info("createPayosPayment - end");
        return toPayosResponse(saved);
    }

    /**
     * Stores the customer's claim of a SWIFT transfer (US-132, SD-epic-15 §3) under the project lock, so a double
     * submit or a concurrent cancel has one winner. The claim proves nothing: never PAID, {@code paid} unchanged.
     * Checks in order: invoice state (a waiting invoice is returned as is), project country, currency, SWIFT
     * configured, amount. The project status is not checked: an issued invoice of a paused project can be paid.
     *
     * @param invoiceId the invoice ID
     * @return the invoice response
     */
    @Override
    @Transactional
    public InvoiceResponse reportTransfer(UUID invoiceId) {
        log.info("reportTransfer - start");
        User customer = getCurrentUser();
        Invoice invoice = findInvoiceById(invoiceId);
        Project project = lockProjectAndReload(invoice);
        requirePayable(invoice);
        if (invoice.getStatus() == InvoiceStatus.AWAITING_CONFIRMATION) {
            log.info("reportTransfer - end: already reported, invoice={}", invoice.getInvoiceNumber());
            return toResponse(invoice);
        }
        PaymentQuote quote = requireSwiftQuote(invoice, project);

        invoice.setStatus(InvoiceStatus.AWAITING_CONFIRMATION);
        invoice.setPaymentMethod(quote.method());
        storePayment(invoice, quote.currency(), quote.amount(), quote.exchangeRate());
        invoice.setTransferReportedAt(AppTime.nowUtc());
        invoice.setTransferRejectedAt(null);
        invoice.setTransferRejectionReason(null);
        Invoice saved = invoiceRepository.save(invoice);

        projectActivityService.record(project, customer,
                "SWIFT transfer reported for invoice " + invoiceLabel(invoice));
        eventPublisher.publishEvent(NotificationEvents.transferReported(saved, project, customer.getId()));

        log.info("reportTransfer - end: invoice={}", invoice.getInvoiceNumber());
        return toResponse(saved);
    }

    /**
     * Returns a reported transfer as not received (US-133, SD-epic-15 §3) under the project lock, so a concurrent
     * confirmation has one winner: AWAITING_CONFIRMATION -> PENDING, the claim is cleared, reason and time are kept
     * until the next claim. {@code transferReportedAt} must be cleared: on a cancelled invoice it means money may
     * still be on its way.
     *
     * @param invoiceId the invoice ID
     * @param rawReason the reason as sent
     * @return the invoice response
     */
    @Override
    @Transactional
    public InvoiceResponse rejectTransfer(UUID invoiceId, String rawReason) {
        log.info("rejectTransfer - start");
        String reason = ChangeRequestWorkflowServiceImpl.normalizeReason(rawReason);
        User admin = getCurrentUser();
        Invoice invoice = findInvoiceById(invoiceId);
        Project project = lockProjectAndReload(invoice);
        if (invoice.getStatus() != InvoiceStatus.AWAITING_CONFIRMATION) {
            throw new AppException(ErrorCode.TRANSFER_NOT_REPORTED);
        }
        // built before the claim is cleared: its dedup scope is the claim time
        NotificationEvent returned = NotificationEvents.transferNotReceived(invoice, project, reason, admin.getId());

        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setPaymentMethod(null);
        storePayment(invoice, null, null, null);
        invoice.setTransferReportedAt(null);
        invoice.setTransferRejectedAt(AppTime.nowUtc());
        invoice.setTransferRejectionReason(reason);
        Invoice saved = invoiceRepository.save(invoice);

        projectActivityService.record(project, admin,
                "SWIFT transfer not received for invoice " + invoiceLabel(invoice));
        eventPublisher.publishEvent(returned);

        log.info("rejectTransfer - end: invoice={}", invoice.getInvoiceNumber());
        return toResponse(saved);
    }

    /**
     * Verifies and processes a PayOS webhook callback, marking the matching invoice as paid.
     * Order (US-2): signature (bad -> {@code INVALID_WEBHOOK_PAYLOAD}) -> success code (else ignored) ->
     * unknown order code (ignored) -> project lock + reload -> already PAID (ignored) -> amount match with the link
     * (else logged, invoice status unchanged) -> PAID. Every ignored case returns normally (HTTP 200).
     * A payment on a CANCELLED invoice (US-125) is recorded the same way, but {@code cancelledAt} and the project
     * status stay and only the admins are notified, because the refund is manual.
     *
     * @param payload the raw webhook payload as sent by PayOS
     */
    @Override
    @Transactional
    public void handlePayosWebhook(Map<String, Object> payload) {
        log.info("handlePayosWebhook - start");
        // BUG-038/039: missing signature or data object -> 400, never reaches the SDK (which would NPE -> 500)
        if (!PayosWebhookGuard.hasVerifiableShape(payload)) {
            log.warn("handlePayosWebhook - end: malformed webhook payload (missing signature or data object)");
            throw new AppException(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
        }
        WebhookData data;
        try {
            data = payOsClient.webhooks().verify(payload);
        } catch (PayOSException e) {
            log.warn("handlePayosWebhook - invalid webhook signature: {}", e.getMessage());
            throw new AppException(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
        } catch (RuntimeException e) {
            // any other SDK failure while normalizing/signing an unverifiable body is a client error, not a 500
            log.warn("handlePayosWebhook - unverifiable webhook payload: {}", e.toString());
            throw new AppException(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
        }
        if (data == null) {
            log.warn("handlePayosWebhook - end: webhook verified without data");
            throw new AppException(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
        }

        // US-2: only a successful payment (top-level and data code "00") may mark an invoice PAID
        String topLevelCode = payload.get("code") != null ? String.valueOf(payload.get("code")) : null;
        if (!PayosWebhookGuard.isSuccess(topLevelCode, data.getCode())) {
            log.warn("handlePayosWebhook - end: non-success webhook ignored, orderCode={}, code={}, dataCode={}, desc={}",
                    data.getOrderCode(), topLevelCode, data.getCode(), data.getDesc());
            return;
        }

        Invoice invoice = invoiceRepository.findByPayosOrderCode(data.getOrderCode()).orElse(null);
        if (invoice == null) {
            log.warn("handlePayosWebhook - end: no invoice for orderCode={}", data.getOrderCode());
            return;
        }
        Project project = lockProjectAndReload(invoice);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            if (PaymentMethods.MANUAL.equals(invoice.getPaymentMethod())) {
                // US-68: money arrived at PayOS after an admin marked the invoice paid; refund is manual
                log.warn("payos payment after manual confirmation invoice={} orderCode={}",
                        invoice.getInvoiceNumber(), data.getOrderCode());
            }
            log.info("handlePayosWebhook - end: invoice {} already paid", invoice.getInvoiceNumber());
            return;
        }
        // US-2/US-131: the paid amount must equal the amount of the stored link, whatever the rate is now
        BigDecimal linkAmount = payosLinkAmount(invoice);
        if (!PayosWebhookGuard.amountMatches(data.getAmount(), linkAmount)) {
            log.error("handlePayosWebhook - end: amount mismatch for invoice {}, expected={}, received={}; invoice stays {}",
                    invoice.getInvoiceNumber(), PayosWebhookGuard.expectedAmount(linkAmount),
                    data.getAmount(), invoice.getStatus());
            return;
        }

        boolean paidAfterCancel = invoice.getStatus() == InvoiceStatus.CANCELLED;
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(PaymentMethods.PAYOS_QR);
        storePayment(invoice, BudgetCurrency.VND, BigDecimal.valueOf(data.getAmount()), invoice.getPayosExchangeRate());
        invoice.setPaidAt(AppTime.nowUtc());
        invoiceRepository.save(invoice);

        applyPayment(invoice, project);
        projectRepository.save(project);

        User customer = project.getCustomer();
        projectActivityService.record(project, customer, "Invoice " + invoiceLabel(invoice) + " paid via PayOS QR"
                + (paidAfterCancel ? AFTER_CANCEL_ACTIVITY : ""));

        // delivered after commit (preferences, dedup per invoice); no admin actor for the webhook (US-45)
        if (paidAfterCancel) {
            log.warn("handlePayosWebhook - payment on cancelled invoice {}, manual refund needed",
                    invoice.getInvoiceNumber());
            eventPublisher.publishEvent(NotificationEvents.paymentAfterCancel(invoice, project));
        } else {
            eventPublisher.publishEvent(NotificationEvents.paymentReceived(invoice, project, null));
        }

        log.info("handlePayosWebhook - end");
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * Applies a payment to the (locked) project, shared by the admin confirmation and the PayOS webhook (US-30,
     * SD-epic-4 §4.5): {@code paid += amount}; a Change Request invoice also adds to {@code crPaid}. A payment never
     * changes the project status: an admin completes the project (US-123). Callers checked PAID first, so an invoice
     * is applied once.
     */
    private static void applyPayment(Invoice invoice, Project project) {
        BigDecimal amount = invoice.getAmount() != null ? invoice.getAmount() : BigDecimal.ZERO;
        project.setPaid(orZero(project.getPaid()).add(amount));
        if (NotificationEvents.isChangeRequestInvoice(invoice)) {
            project.setCrPaid(orZero(project.getCrPaid()).add(amount));
        }
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    /**
     * Invoice number for activity texts; a CR invoice also names the CR code, e.g. {@code INV-2026-0007 (CR-01)}.
     */
    private static String invoiceLabel(Invoice invoice) {
        String crCode = changeRequestCodeOf(invoice);
        return crCode == null ? invoice.getInvoiceNumber() : invoice.getInvoiceNumber() + " (" + crCode + ")";
    }

    private static String changeRequestCodeOf(Invoice invoice) {
        ChangeRequest cr = invoice.getChangeRequest();
        return cr == null ? null : ChangeRequestMapper.code(cr.getSeq());
    }

    /**
     * True when the invoice still has a PayOS payment link that can be paid: order code set and not expired. A null
     * expiry counts as open (BUG fix US-68-BE-1 attempt 2: {@code createPayosPayment} sends no {@code expiredAt},
     * so PayOS links carry no stored expiry and must still be cancelled).
     */
    static boolean hasOpenPayosLink(Invoice invoice) {
        return invoice.getPayosOrderCode() != null
                && (invoice.getPayosExpiredAt() == null || invoice.getPayosExpiredAt().isAfter(AppTime.nowUtc()));
    }

    /** Stores what was really paid (US-131); {@code amount} and the project totals stay in the invoice currency. */
    private static void storePayment(Invoice invoice, BudgetCurrency currency, BigDecimal amount, BigDecimal rate) {
        invoice.setPaymentCurrency(currency);
        invoice.setPaymentAmount(amount);
        invoice.setExchangeRate(rate);
    }

    /** VND amount of the stored PayOS link; links created before 076 have none and were for the invoice amount. */
    private static BigDecimal payosLinkAmount(Invoice invoice) {
        return invoice.getPayosAmount() != null ? BigDecimal.valueOf(invoice.getPayosAmount()) : invoice.getAmount();
    }

    /** Whole VND amount to pay by PayOS, after the country, currency and limit checks (US-131). */
    private PaymentQuote requirePayosQuote(Invoice invoice, Project project) {
        if (!PaymentMethods.PAYOS_QR.equals(PaymentConversion.methodFor(project.getCountry()))) {
            throw new AppException(ErrorCode.PAYMENT_METHOD_NOT_AVAILABLE);
        }
        PaymentQuote quote = quoteOf(invoice, project)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_CURRENCY_NOT_SUPPORTED));
        if (!paymentProperties.payos().allows(quote.amount())) {
            log.warn("createPayosPayment - amount outside the PayOS limits, invoice={}", invoice.getInvoiceNumber());
            throw new AppException(ErrorCode.PAYMENT_AMOUNT_OUT_OF_RANGE);
        }
        return quote;
    }

    /** USD amount to pay by SWIFT, after the country, currency, configuration and amount checks (US-132). */
    private PaymentQuote requireSwiftQuote(Invoice invoice, Project project) {
        if (!PaymentMethods.SWIFT.equals(PaymentConversion.methodFor(project.getCountry()))) {
            throw new AppException(ErrorCode.PAYMENT_METHOD_NOT_AVAILABLE);
        }
        PaymentQuote quote = quoteOf(invoice, project)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_CURRENCY_NOT_SUPPORTED));
        if (!swiftSettingsRepository.existsById(SwiftSettings.SINGLETON_ID)) {
            throw new AppException(ErrorCode.SWIFT_NOT_CONFIGURED);
        }
        if (quote.amount().signum() <= 0) {
            throw new AppException(ErrorCode.PAYMENT_AMOUNT_OUT_OF_RANGE);
        }
        return quote;
    }

    private Optional<PaymentQuote> quoteOf(Invoice invoice, Project project) {
        return PaymentConversion.quote(project.getCountry(), ProjectMoney.currencyOf(project), invoice.getAmount(),
                paymentProperties.usdVndRate());
    }

    /** Stored payment values when there are any, else a live quote while the invoice is unpaid, else null (US-131). */
    private InvoiceSettlement settlementOf(Invoice invoice, Project project) {
        if (invoice.getPaymentCurrency() != null) {
            return new InvoiceSettlement(invoice.getPaymentMethod(), invoice.getPaymentCurrency(),
                    invoice.getPaymentAmount(), invoice.getExchangeRate(), true);
        }
        if (!invoice.getStatus().isUnpaid()) {
            return null;
        }
        return quoteOf(invoice, project)
                .map(quote -> new InvoiceSettlement(quote.method(), quote.currency(), quote.amount(),
                        quote.exchangeRate(), false))
                .orElse(null);
    }

    /** Requires an invoice, read under the project lock, that is neither PAID nor CANCELLED. */
    private static void requirePayable(Invoice invoice) {
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new AppException(ErrorCode.INVOICE_CANCELLED);
        }
    }

    /**
     * True for an invoice cancelled with its project while a reported transfer was waiting (US-134). The claim time is
     * the only sign that money may still arrive; "Not received" clears it.
     */
    private static boolean isCancelledWithReportedTransfer(Invoice invoice) {
        return invoice.getStatus() == InvoiceStatus.CANCELLED && invoice.getTransferReportedAt() != null;
    }

    private Invoice findInvoiceById(UUID id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND));
    }

    private InvoiceResponse toResponse(Invoice invoice) {
        Project project = invoice.getProject();
        return InvoiceResponse.builder()
                .id(invoice.getId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .projectId(project.getId())
                .projectName(project.getName())
                .projectCode(project.getCode())
                .customerName(project.getCustomer().getFullName())
                .kind(invoice.getKind())
                .amount(invoice.getAmount())
                .currency(ProjectMoney.currencyOf(project))
                .status(invoice.getStatus())
                .paymentMethod(invoice.getPaymentMethod())
                .paidAt(AppTime.toInstant(invoice.getPaidAt()))
                .dueAt(AppTime.toInstant(invoice.getDueAt()))
                .cancelledAt(AppTime.toInstant(invoice.getCancelledAt()))
                .cancelReason(invoice.getCancelReason())
                .createdAt(AppTime.toInstant(invoice.getCreatedAt()))
                .transferReportedAt(AppTime.toInstant(invoice.getTransferReportedAt()))
                .transferRejectedAt(AppTime.toInstant(invoice.getTransferRejectedAt()))
                .transferRejectionReason(invoice.getTransferRejectionReason())
                .orderCode(invoice.getPayosOrderCode())
                .changeRequestId(invoice.getChangeRequest() != null ? invoice.getChangeRequest().getId() : null)
                .changeRequestCode(changeRequestCodeOf(invoice))
                .period(periodOf(invoice))
                .settlement(settlementOf(invoice, project))
                .build();
    }

    private static InvoicePeriodResponse periodOf(Invoice invoice) {
        return invoice.getKind() != InvoiceKind.PERIOD ? null
                : new InvoicePeriodResponse(invoice.getPeriodStart(), invoice.getPeriodEnd(), invoice.getStoryPoints(),
                        invoice.getPointRate(), invoice.getNote());
    }

    private PayOsPaymentResponse toPayosResponse(Invoice invoice) {
        return PayOsPaymentResponse.builder()
                .invoiceId(invoice.getId())
                .orderCode(invoice.getPayosOrderCode())
                .amount(PaymentConversion.wholeVnd(payosLinkAmount(invoice)))
                .invoiceAmount(invoice.getAmount())
                .invoiceCurrency(ProjectMoney.currencyOf(invoice.getProject()))
                .exchangeRate(invoice.getPayosExchangeRate())
                .checkoutUrl(invoice.getPayosCheckoutUrl())
                .qrCode(invoice.getPayosQrCode())
                .expiredAt(AppTime.toInstant(invoice.getPayosExpiredAt()))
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

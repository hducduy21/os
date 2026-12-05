package com.fis.OS.service;

import com.fis.OS.config.PayOsProperties;
import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.dto.response.PayOsPaymentResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.impl.InvoiceServiceImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.payos.PayOS;
import vn.payos.exception.WebhookException;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.v2.paymentRequests.PaymentLinkStatus;
import vn.payos.model.webhooks.WebhookData;
import vn.payos.service.blocking.v2.paymentRequests.PaymentRequestsService;
import vn.payos.service.blocking.webhooks.WebhooksService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link InvoiceServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class InvoiceServiceImplTest {

    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private PayOS payOsClient;
    @Mock
    private PayOsProperties payOsProperties;
    @Mock
    private PaymentRequestsService paymentRequestsService;
    @Mock
    private WebhooksService webhooksService;
    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private InvoiceServiceImpl invoiceService;

    private static final String EMAIL = "customer@example.com";
    private static final UUID INVOICE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID INVOICE_ID_2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID INVOICE_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");

    private User customer;
    private Project project;

    @BeforeEach
    void setUp() {
        customer = buildUser(EMAIL, Role.CUSTOMER);
        project = buildProject();
        var auth = new UsernamePasswordAuthenticationToken(EMAIL, null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // -------------------------------------------------------------------------
    // getMyInvoices
    // -------------------------------------------------------------------------

    @Test
    void getMyInvoices_returnsMappedInvoices() {
        Invoice inv = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(inv));

        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getAmount()).isEqualByComparingTo("495");
    }

    @Test
    void getMyInvoices_noInvoices_returnsEmptyList() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(Collections.emptyList());

        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // getMyInvoiceStats
    // -------------------------------------------------------------------------

    @Test
    void getMyInvoiceStats_allPaid_correctTotalPaid() {
        Invoice i1 = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice i2 = buildInvoice(INVOICE_ID_2, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PAID, new BigDecimal("995"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(List.of(i1, i2));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getTotalPaid()).isEqualByComparingTo("1490");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("0");
        assertThat(stats.getTotalInvoices()).isEqualTo(2);
        assertThat(stats.getUpcomingCount()).isEqualTo(0);
    }

    @Test
    void getMyInvoiceStats_mixedStatus_correctCalculation() {
        Invoice paid = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice pending = buildInvoice(INVOICE_ID_2, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, new BigDecimal("995"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(List.of(paid, pending));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getTotalPaid()).isEqualByComparingTo("495");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("995");
        assertThat(stats.getUpcomingCount()).isEqualTo(1);
    }

    @Test
    void getMyInvoiceStats_noInvoices_allZero() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(Collections.emptyList());

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getTotalPaid()).isEqualByComparingTo("0");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("0");
        assertThat(stats.getTotalInvoices()).isEqualTo(0);
    }

    @Test
    void getMyInvoiceStats_mixedCurrencies_totalsPerCurrencyAndScalarsVndOnly() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(List.of(
                invoiceIn(BudgetCurrency.VND, InvoiceStatus.PAID, "100"),
                invoiceIn(null, InvoiceStatus.PAID, "50"),
                invoiceIn(null, InvoiceStatus.PENDING, "30"),
                invoiceIn(BudgetCurrency.USD, InvoiceStatus.PAID, "10.25"),
                invoiceIn(BudgetCurrency.USD, InvoiceStatus.PENDING, "5.50"),
                invoiceIn(BudgetCurrency.AUD, InvoiceStatus.PENDING, "8")));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getByCurrency()).containsOnlyKeys(
                BudgetCurrency.VND, BudgetCurrency.USD, BudgetCurrency.AUD);
        assertCurrencyStats(stats, BudgetCurrency.VND, "150", "30");
        assertCurrencyStats(stats, BudgetCurrency.USD, "10.25", "5.50");
        assertCurrencyStats(stats, BudgetCurrency.AUD, "0", "8");
        assertThat(stats.getTotalPaid()).isEqualByComparingTo("150");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("30");
        assertThat(stats.getTotalInvoices()).isEqualTo(6);
        assertThat(stats.getUpcomingCount()).isEqualTo(3);
    }

    @Test
    void getMyInvoiceStats_onlyUsd_scalarsZero() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(List.of(
                invoiceIn(BudgetCurrency.USD, InvoiceStatus.PENDING, "5")));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getByCurrency()).containsOnlyKeys(BudgetCurrency.USD);
        assertThat(stats.getTotalPaid()).isEqualByComparingTo("0");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("0");
        assertThat(stats.getUpcomingCount()).isEqualTo(1);
    }

    @Test
    void getMyInvoiceStats_noInvoices_emptyByCurrency() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(Collections.emptyList());

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getByCurrency()).isEmpty();
        assertThat(stats.getUpcomingCount()).isZero();
    }

    private Invoice invoiceIn(BudgetCurrency currency, InvoiceStatus status, String amount) {
        Invoice invoice = buildInvoice(UUID.randomUUID(), InvoiceKind.DEPOSIT, status, new BigDecimal(amount));
        Project owner = buildProject();
        owner.setBudgetCurrency(currency);
        invoice.setProject(owner);
        return invoice;
    }

    private void assertCurrencyStats(InvoiceStatsResponse stats, BudgetCurrency currency,
                                     String paid, String upcoming) {
        assertThat(stats.getByCurrency().get(currency).getTotalPaid()).isEqualByComparingTo(paid);
        assertThat(stats.getByCurrency().get(currency).getUpcomingAmount()).isEqualByComparingTo(upcoming);
    }

    // -------------------------------------------------------------------------
    // payInvoice
    // -------------------------------------------------------------------------

    @Test
    void payInvoice_pendingInvoice_marksAsPaid() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.payInvoice(INVOICE_ID, req);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("bank_transfer");
        assertThat(invoice.getPaidAt()).isNotNull();
    }

    @Test
    void payInvoice_depositInvoice_updatesProjectPaid() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        project.setPaid(BigDecimal.ZERO);
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("credit_card");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.payInvoice(INVOICE_ID, req);

        assertThat(project.getPaid()).isEqualByComparingTo("495");
    }

    @Test
    void payInvoice_finalBalanceInvoice_marksProjectCompleted() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, new BigDecimal("995"));
        project.setPaid(new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.payInvoice(INVOICE_ID, req);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
    }

    @Test
    void payInvoice_alreadyPaid_throwsPaymentAlreadyProcessed() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.payInvoice(INVOICE_ID, new PayInvoiceRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    @Test
    void payInvoice_notFound_throwsInvoiceNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.payInvoice(INVOICE_ID_NOT_FOUND, new PayInvoiceRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVOICE_NOT_FOUND);
    }

    @Test
    void payInvoice_sendsNotificationToUser() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.payInvoice(INVOICE_ID, req);

        verify(notificationService).createNotification(
                eq(customer), any(), any(), eq(NotificationKind.PAYMENT), any());
    }

    // -------------------------------------------------------------------------
    // getAllInvoices
    // -------------------------------------------------------------------------

    @Test
    void getAllInvoices_returnsAllInvoices() {
        Invoice i1 = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice i2 = buildInvoice(INVOICE_ID_2, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("745"));
        when(invoiceRepository.findAll()).thenReturn(List.of(i1, i2));

        List<InvoiceResponse> result = invoiceService.getAllInvoices();

        assertThat(result).hasSize(2);
    }

    // -------------------------------------------------------------------------
    // confirmPayment
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_pendingInvoice_marksAsPaid() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        User admin = buildUser("admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaidAt()).isNotNull();
    }

    @Test
    void confirmPayment_alreadyPaid_throwsPaymentAlreadyProcessed() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        User admin = buildUser("admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.confirmPayment(INVOICE_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    @Test
    void confirmPayment_sendsNotificationToCustomer() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        User admin = buildUser("admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        verify(notificationService).createNotification(
                eq(customer), any(), any(), eq(NotificationKind.PAYMENT), any());
    }

    // -------------------------------------------------------------------------
    // createPayosPayment
    // -------------------------------------------------------------------------

    @Test
    void createPayosPayment_pendingInvoice_createsNewLink() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        CreatePaymentLinkResponse payosResponse = buildPayosResponse(123456L, "link-1",
                "https://pay.payos.vn/web/link-1", "00020101...qrdata");

        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost:5173/payment/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost:5173/payment/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any())).thenReturn(payosResponse);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        PayOsPaymentResponse result = invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(result.getOrderCode()).isEqualTo(123456L);
        assertThat(result.getCheckoutUrl()).isEqualTo("https://pay.payos.vn/web/link-1");
        assertThat(result.getQrCode()).isEqualTo("00020101...qrdata");
        assertThat(invoice.getPayosOrderCode()).isEqualTo(123456L);
        assertThat(invoice.getPayosPaymentLinkId()).isEqualTo("link-1");
    }

    @Test
    void createPayosPayment_existingValidLink_reusesWithoutCallingPayOs() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        invoice.setPayosOrderCode(111L);
        invoice.setPayosCheckoutUrl("https://pay.payos.vn/web/existing");
        invoice.setPayosQrCode("existing-qr");
        invoice.setPayosExpiredAt(LocalDateTime.now().plusMinutes(10));

        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        PayOsPaymentResponse result = invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(result.getOrderCode()).isEqualTo(111L);
        assertThat(result.getQrCode()).isEqualTo("existing-qr");
        verifyNoInteractions(payOsClient);
    }

    @Test
    void createPayosPayment_alreadyPaid_throwsPaymentAlreadyProcessed() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.createPayosPayment(INVOICE_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    // -------------------------------------------------------------------------
    // handlePayosWebhook
    // -------------------------------------------------------------------------

    @Test
    void handlePayosWebhook_validSignature_marksInvoicePaid() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        invoice.setPayosOrderCode(123456L);
        project.setPaid(BigDecimal.ZERO);
        Map<String, Object> payload = Map.of("orderCode", 123456L);
        WebhookData data = buildWebhookData(123456L, 495L);

        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("PAYOS_QR");
        assertThat(project.getPaid()).isEqualByComparingTo("495");
        verify(notificationService).createNotification(
                eq(customer), any(), any(), eq(NotificationKind.PAYMENT), any());
    }

    @Test
    void handlePayosWebhook_invalidSignature_throwsInvalidWebhookPayload() {
        Map<String, Object> payload = Map.of("orderCode", 123456L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenThrow(new WebhookException("invalid signature"));

        assertThatThrownBy(() -> invoiceService.handlePayosWebhook(payload))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
    }

    @Test
    void handlePayosWebhook_noMatchingInvoice_doesNothing() {
        Map<String, Object> payload = Map.of("orderCode", 999L);
        WebhookData data = buildWebhookData(999L, 495L);

        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);
        when(invoiceRepository.findByPayosOrderCode(999L)).thenReturn(Optional.empty());

        invoiceService.handlePayosWebhook(payload);

        verifyNoInteractions(notificationService);
    }

    @Test
    void handlePayosWebhook_alreadyPaid_isIdempotent() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        invoice.setPayosOrderCode(123456L);
        Map<String, Object> payload = Map.of("orderCode", 123456L);
        WebhookData data = buildWebhookData(123456L, 495L);

        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));

        invoiceService.handlePayosWebhook(payload);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    // -------------------------------------------------------------------------
    // currency (US-32)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = BudgetCurrency.class, names = {"USD", "EUR", "SGD", "AUD"})
    void createPayosPayment_nonVnd_isRejectedWithoutPayOsCall(BudgetCurrency currency) {
        project.setBudgetCurrency(currency);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        // a still valid stored link must not be handed out either
        invoice.setPayosOrderCode(111L);
        invoice.setPayosCheckoutUrl("https://pay.payos.vn/web/existing");
        invoice.setPayosQrCode("existing-qr");
        invoice.setPayosExpiredAt(LocalDateTime.now().plusMinutes(10));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.createPayosPayment(INVOICE_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_CURRENCY_NOT_SUPPORTED);

        verifyNoInteractions(payOsClient, paymentRequestsService);
        verify(invoiceRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "VND, 50.000.000 VND", "NULL, 50.000.000 VND", "USD, '50.000.000,00 USD'"})
    void payInvoice_notificationTextAndResponseUseProjectCurrency(BudgetCurrency currency, String money) {
        Invoice invoice = pendingInvoiceIn(currency);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        InvoiceResponse result = invoiceService.payInvoice(INVOICE_ID, req);

        assertThat(result.getCurrency()).isEqualTo(currency != null ? currency : BudgetCurrency.VND);
        assertNotificationText("Payment received",
                "Your payment of " + money + " for Test Project has been received.");
    }

    @Test
    void confirmPayment_notificationTextUsesProjectCurrency() {
        pendingInvoiceIn(BudgetCurrency.USD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        assertNotificationText("Payment confirmed",
                "Your payment of 50.000.000,00 USD for Test Project has been confirmed.");
    }

    @Test
    void handlePayosWebhook_notificationTextUsesProjectCurrency() {
        project.setBudgetCurrency(BudgetCurrency.VND);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal("50000000.00"));
        Map<String, Object> payload = Map.of("orderCode", 123456L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(123456L, 50000000L));
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertNotificationText("Payment received",
                "Your payment of 50.000.000 VND for Test Project has been received.");
    }

    private Invoice pendingInvoiceIn(BudgetCurrency currency) {
        project.setBudgetCurrency(currency);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal("50000000.00"));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        return invoice;
    }

    private void assertNotificationText(String title, String text) {
        verify(notificationService).createNotification(
                customer, title, text, NotificationKind.PAYMENT, "Test Project");
    }

    // -------------------------------------------------------------------------
    // project row lock (BUG-025)
    // -------------------------------------------------------------------------

    @Test
    void payInvoice_locksProjectAndReloadsInvoiceBeforeWriting() {
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.payInvoice(INVOICE_ID, new PayInvoiceRequest());

        assertLockedBeforeWrites(invoice);
    }

    @Test
    void confirmPayment_locksProjectAndReloadsInvoiceBeforeWriting() {
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        assertLockedBeforeWrites(invoice);
    }

    @Test
    void handlePayosWebhook_locksProjectAndReloadsInvoiceBeforeWriting() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);

        invoiceService.handlePayosWebhook(payload);

        assertLockedBeforeWrites(invoice);
    }

    @Test
    void payInvoice_addsToThePaidAmountReloadedUnderTheLock() {
        pendingInvoiceIn(BudgetCurrency.VND);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        // another payment committed first: the locked reload brings in its total
        doAnswer(invocation -> {
            project.setPaid(new BigDecimal("1000"));
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);

        invoiceService.payInvoice(INVOICE_ID, new PayInvoiceRequest());

        assertThat(project.getPaid()).isEqualByComparingTo("50001000");
    }

    @Test
    void payInvoice_paidMeanwhile_isRejectedAfterTheLock() {
        Invoice invoice = pendingInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        paidByConcurrentRequest(invoice);

        assertAlreadyProcessed(() -> invoiceService.payInvoice(INVOICE_ID, new PayInvoiceRequest()));

        assertNothingWritten();
    }

    @Test
    void confirmPayment_paidMeanwhile_isRejectedAfterTheLock() {
        Invoice invoice = pendingInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        paidByConcurrentRequest(invoice);

        assertAlreadyProcessed(() -> invoiceService.confirmPayment(INVOICE_ID));

        assertNothingWritten();
    }

    @Test
    void handlePayosWebhook_paidMeanwhile_isIgnoredAfterTheLock() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        paidByConcurrentRequest(invoice);

        invoiceService.handlePayosWebhook(payload);

        assertNothingWritten();
    }

    private Invoice pendingInvoice() {
        return buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
    }

    private Map<String, Object> stubWebhookFor(Invoice invoice) {
        Map<String, Object> payload = Map.of("orderCode", 123456L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(123456L, 495L));
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));
        return payload;
    }

    private void paidByConcurrentRequest(Invoice invoice) {
        // lenient: the same mock is first called with the (project, lock mode) overload
        lenient().doAnswer(invocation -> {
            invoice.setStatus(InvoiceStatus.PAID);
            return null;
        }).when(entityManager).refresh(invoice);
    }

    private void assertLockedBeforeWrites(Invoice invoice) {
        InOrder order = inOrder(entityManager, invoiceRepository, projectRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(invoice);
        order.verify(invoiceRepository).save(invoice);
        order.verify(projectRepository).save(project);
    }

    private void assertAlreadyProcessed(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    private void assertNothingWritten() {
        assertThat(project.getPaid()).isEqualByComparingTo("0");
        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(projectRepository, notificationService, projectActivityService);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(String email, Role role) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .fullName("User Name")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject() {
        return Project.builder()
                .id(UUID.randomUUID())
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .stage(ProjectStage.BUILD)
                .status(ProjectStatus.ACTIVE)
                .price(new BigDecimal("1490"))
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .build();
    }

    private CreatePaymentLinkResponse buildPayosResponse(long orderCode, String paymentLinkId,
                                                          String checkoutUrl, String qrCode) {
        return CreatePaymentLinkResponse.builder()
                .bin("970422")
                .accountNumber("0123456789")
                .accountName("FIS COMPANY")
                .amount(495L)
                .description("INV-2025-0001")
                .orderCode(orderCode)
                .currency("VND")
                .paymentLinkId(paymentLinkId)
                .status(PaymentLinkStatus.PENDING)
                .expiredAt(System.currentTimeMillis() / 1000 + 900)
                .checkoutUrl(checkoutUrl)
                .qrCode(qrCode)
                .build();
    }

    private WebhookData buildWebhookData(long orderCode, long amount) {
        return WebhookData.builder()
                .orderCode(orderCode)
                .amount(amount)
                .description("INV-2025-0001")
                .accountNumber("0123456789")
                .reference("REF123")
                .transactionDateTime("2026-06-25 10:00:00")
                .currency("VND")
                .paymentLinkId("link-1")
                .code("00")
                .desc("success")
                .counterAccountBankId("")
                .counterAccountBankName("")
                .counterAccountName("")
                .counterAccountNumber("")
                .virtualAccountName("")
                .virtualAccountNumber("")
                .build();
    }

    private Invoice buildInvoice(UUID id, InvoiceKind kind, InvoiceStatus status, BigDecimal amount) {
        return Invoice.builder()
                .id(id)
                .invoiceNumber("INV-2025-0001")
                .project(project)
                .kind(kind)
                .amount(amount)
                .status(status)
                .build();
    }
}

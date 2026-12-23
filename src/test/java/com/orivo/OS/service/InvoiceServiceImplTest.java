package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.service.NotificationContentRenderer;
import com.orivo.OS.service.NotificationMessages;
import com.orivo.OS.service.NotificationSubject;
import com.orivo.OS.service.RenderedNotification;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import com.orivo.OS.dto.event.InvoiceMarkedPaidEvent;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.config.PayOsProperties;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.response.InvoiceSettlement;
import org.mockito.Spy;
import org.springframework.test.util.ReflectionTestUtils;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.InvoiceStatsResponse;
import com.orivo.OS.dto.response.PayOsPaymentResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.impl.InvoiceServiceImpl;
import com.orivo.OS.support.JvmZone;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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
    private ApplicationEventPublisher eventPublisher;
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
    @Mock
    private SwiftSettingsRepository swiftSettingsRepository;

    @Spy
    private PaymentProperties paymentProperties = paymentProperties("26000", 1L, 9_999_999_999_999L);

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
    // getAllInvoices
    // -------------------------------------------------------------------------

    @Test
    void getAllInvoices_returnsAllInvoices() {
        Invoice i1 = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice i2 = buildInvoice(INVOICE_ID_2, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("745"));
        when(invoiceRepository.findAll()).thenReturn(List.of(i1, i2));

        List<InvoiceResponse> result = invoiceService.getAllInvoices(null);

        assertThat(result).hasSize(2);
    }

    // -------------------------------------------------------------------------
    // InvoiceResponse.orderCode (US-42)
    // -------------------------------------------------------------------------

    @Test
    void getMyInvoices_withPayosOrderCode_exposesOrderCode() {
        Invoice inv = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        inv.setPayosOrderCode(1765000000123L);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of(inv));

        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result.get(0).getOrderCode()).isEqualTo(1765000000123L);
    }

    @Test
    void getMyInvoices_withoutPayosOrderCode_orderCodeIsNull() {
        Invoice inv = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of(inv));

        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result.get(0).getOrderCode()).isNull();
    }

    @Test
    void getAllInvoices_mapsOrderCodePerInvoice() {
        Invoice linked = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        linked.setPayosOrderCode(555L);
        Invoice unlinked = buildInvoice(INVOICE_ID_2, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, new BigDecimal("745"));
        when(invoiceRepository.findAll()).thenReturn(List.of(linked, unlinked));

        List<InvoiceResponse> result = invoiceService.getAllInvoices(null);

        assertThat(result).extracting(InvoiceResponse::getOrderCode).containsExactly(555L, null);
    }

    @Test
    void getMyInvoices_afterLinkRegenerated_returnsNewOrderCode() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        invoice.setPayosOrderCode(111L);
        invoice.setPayosExpiredAt(JvmZone.utcNow().minusMinutes(1));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any()))
                .thenReturn(buildPayosResponse(222L, "link-2", "https://pay/new", "qr"));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of(invoice));

        invoiceService.createPayosPayment(INVOICE_ID);
        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result.get(0).getOrderCode()).isEqualTo(222L).isNotEqualTo(111L);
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

        LocalDateTime before = JvmZone.utcNow();
        try (JvmZone zone = JvmZone.vietnam()) {
            invoiceService.confirmPayment(INVOICE_ID);
        }

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaidAt()).isBetween(before, JvmZone.utcNow());
    }

    @Test
    void createPayosPayment_expiry_isStoredAsUtcAndReturnedAsSameInstant() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        CreatePaymentLinkResponse payosResponse = buildPayosResponse(1L, "link-1", "https://pay", "qr");
        Instant expiry = Instant.parse("2026-12-13T05:04:03Z");
        payosResponse.setExpiredAt(expiry.getEpochSecond());
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any())).thenReturn(payosResponse);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        PayOsPaymentResponse result;
        try (JvmZone zone = JvmZone.vietnam()) {
            result = invoiceService.createPayosPayment(INVOICE_ID);
        }

        assertThat(invoice.getPayosExpiredAt()).isEqualTo(LocalDateTime.of(2026, 12, 13, 5, 4, 3));
        assertThat(result.getExpiredAt()).isEqualTo(expiry);
    }

    @Test
    void createPayosPayment_linkExpiredInUtc_isNotReusedOnNonUtcJvm() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        invoice.setPayosOrderCode(111L);
        invoice.setPayosExpiredAt(JvmZone.utcNow().minusMinutes(1));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any()))
                .thenReturn(buildPayosResponse(222L, "link-2", "https://pay/new", "qr"));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        try (JvmZone zone = JvmZone.vietnam()) {
            assertThat(invoiceService.createPayosPayment(INVOICE_ID).getOrderCode()).isEqualTo(222L);
        }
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
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void confirmPayment_publishesPaymentReceivedWithAdminAsActor() {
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

        assertPaymentReceived(publishedEvent(), admin.getId(), "495", "VND");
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
        invoice.setPayosExpiredAt(JvmZone.utcNow().plusMinutes(10));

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
        Map<String, Object> payload = successPayload(123456L);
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
        assertPaymentReceived(publishedEvent(), null, "495", "VND");
    }

    @Test
    void handlePayosWebhook_invalidSignature_throwsInvalidWebhookPayload() {
        Map<String, Object> payload = Map.of("orderCode", 123456L, "signature", "sig", "data", Map.of());
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenThrow(new WebhookException("invalid signature"));

        assertThatThrownBy(() -> invoiceService.handlePayosWebhook(payload))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
    }

    @Test
    void handlePayosWebhook_noMatchingInvoice_doesNothing() {
        Map<String, Object> payload = successPayload(999L);
        WebhookData data = buildWebhookData(999L, 495L);

        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);
        when(invoiceRepository.findByPayosOrderCode(999L)).thenReturn(Optional.empty());

        invoiceService.handlePayosWebhook(payload);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void handlePayosWebhook_alreadyPaid_isIdempotent() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        invoice.setPayosOrderCode(123456L);
        Map<String, Object> payload = successPayload(123456L);
        WebhookData data = buildWebhookData(123456L, 495L);

        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));

        invoiceService.handlePayosWebhook(payload);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    // -------------------------------------------------------------------------
    // currency (US-32)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = BudgetCurrency.class, names = {"EUR", "SGD", "AUD"})
    void createPayosPayment_legacyCurrency_isRejectedWithoutPayOsCall(BudgetCurrency currency) {
        project.setBudgetCurrency(currency);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        // a still valid stored link must not be handed out either
        invoice.setPayosOrderCode(111L);
        invoice.setPayosCheckoutUrl("https://pay.payos.vn/web/existing");
        invoice.setPayosQrCode("existing-qr");
        invoice.setPayosExpiredAt(JvmZone.utcNow().plusMinutes(10));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.createPayosPayment(INVOICE_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_CURRENCY_NOT_SUPPORTED);

        verifyNoInteractions(payOsClient, paymentRequestsService);
        verify(invoiceRepository, never()).save(any());
    }

    @Test
    void confirmPayment_notificationTextUsesProjectCurrency() {
        pendingInvoiceIn(BudgetCurrency.USD);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        NotificationEvent event = publishedEvent();
        assertPaymentReceived(event, customer.getId(), "50000000.00", "USD");
        assertNotificationText(event, BudgetCurrency.USD, "USD 50,000,000.00");
    }

    @Test
    void handlePayosWebhook_notificationTextUsesProjectCurrency() {
        project.setBudgetCurrency(BudgetCurrency.VND);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal("50000000.00"));
        Map<String, Object> payload = successPayload(123456L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(123456L, 50000000L));
        when(invoiceRepository.findByPayosOrderCode(123456L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        NotificationEvent event = publishedEvent();
        assertPaymentReceived(event, null, "50000000.00", "VND");
        assertNotificationText(event, BudgetCurrency.VND, "VND 50,000,000");
    }

    // -------------------------------------------------------------------------
    // mark as paid outside the app (US-68)
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_setsManualMethodAndRecordsActivity() {
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        User admin = buildUser(EMAIL, Role.ADMIN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));

        InvoiceResponse response = invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getPaymentMethod()).isEqualTo("MANUAL");
        assertThat(response.getPaymentMethod()).isEqualTo("MANUAL");
        verify(projectActivityService).record(project, admin,
                "Payment marked as paid outside the app for invoice INV-2025-0001");
        // no PayOS link: nothing to cancel, no SDK call inside the transaction
        verify(eventPublisher, never()).publishEvent(any(InvoiceMarkedPaidEvent.class));
        verifyNoInteractions(payOsClient);
    }

    @Test
    void confirmPayment_openPayosLink_publishesCancelEventAndKeepsLinkFields() {
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        invoice.setPayosOrderCode(111L);
        invoice.setPayosExpiredAt(JvmZone.utcNow().plusMinutes(10));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        verify(eventPublisher).publishEvent(new InvoiceMarkedPaidEvent(INVOICE_ID, 111L));
        assertThat(invoice.getPayosOrderCode()).isEqualTo(111L);
        assertThat(invoice.getPayosExpiredAt()).isNotNull();
        verifyNoInteractions(payOsClient);
    }

    @Test
    void confirmPayment_payosLinkWithoutExpiry_isTreatedAsOpenAndPublishesCancelEvent() {
        // createPayosPayment sends no expiredAt, so stored links usually have a null expiry
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        invoice.setPayosOrderCode(222L);
        invoice.setPayosExpiredAt(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        verify(eventPublisher).publishEvent(new InvoiceMarkedPaidEvent(INVOICE_ID, 222L));
        assertThat(invoice.getPayosOrderCode()).isEqualTo(222L);
        verifyNoInteractions(payOsClient);
    }

    @Test
    void confirmPayment_expiredPayosLink_publishesNoCancelEvent() {
        Invoice invoice = pendingInvoiceIn(BudgetCurrency.VND);
        invoice.setPayosOrderCode(111L);
        invoice.setPayosExpiredAt(JvmZone.utcNow().minusMinutes(1));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));

        invoiceService.confirmPayment(INVOICE_ID);

        verify(eventPublisher, never()).publishEvent(any(InvoiceMarkedPaidEvent.class));
    }

    @Test
    void confirmPayment_crFinalBalance_neverCompletesTheProject() {
        Invoice invoice = crInvoice(InvoiceStatus.PENDING);
        invoice.setKind(InvoiceKind.FINAL_BALANCE);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertCrDepositApplied("495", "495");
    }

    @Test
    void handlePayosWebhook_crFinalBalance_neverCompletesTheProject() {
        Invoice invoice = crInvoice(InvoiceStatus.PENDING);
        invoice.setKind(InvoiceKind.FINAL_BALANCE);
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertCrDepositApplied("495", "495");
    }

    @Test
    void handlePayosWebhook_afterManualConfirmation_isNoOpAndKeepsManual() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        invoice.setPaymentMethod("MANUAL");
        Map<String, Object> payload = stubWebhookFor(invoice);

        assertThatCode(() -> invoiceService.handlePayosWebhook(payload)).doesNotThrowAnyException();

        assertThat(invoice.getPaymentMethod()).isEqualTo("MANUAL");
        assertNothingWritten();
    }

    private NotificationEvent publishedEvent() {
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private void assertPaymentReceived(NotificationEvent event, UUID actor, String amount, String currency) {
        assertThat(event.types())
                .containsExactly(NotificationType.PAYMENT_RECEIVED, NotificationType.ADMIN_PAYMENT_RECEIVED);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.invoiceId()).isEqualTo(INVOICE_ID);
        assertThat(event.actorUserId()).isEqualTo(actor);
        assertThat(event.params()).containsOnlyKeys("invoiceNumber", "amount", "currency")
                .containsEntry("amount", amount).containsEntry("currency", currency);
        assertThat(event.dedupKey(NotificationType.PAYMENT_RECEIVED)).isEqualTo("PAYMENT_RECEIVED:" + INVOICE_ID);
    }

    /** The text the customer gets for the event, rendered with the real bundle. */
    private void assertNotificationText(NotificationEvent event, BudgetCurrency currency, String money) {
        RenderedNotification text = new NotificationContentRenderer(new NotificationMessages()).render(
                NotificationType.PAYMENT_RECEIVED, EmailLanguage.EN, event.params(),
                new NotificationSubject(project.getId(), "ORV-2026-0001", "Test Project", currency, null));
        assertThat(text.title()).isEqualTo("Payment received");
        assertThat(text.body()).isEqualTo("Your payment of " + money + " for invoice "
                + event.params().get("invoiceNumber") + " (project \"Test Project\") has been received.");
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

    // -------------------------------------------------------------------------
    // project row lock (BUG-025)
    // -------------------------------------------------------------------------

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

    @Test
    void confirmPayment_addsToThePaidAmountReloadedUnderTheLock() {
        pendingInvoiceIn(BudgetCurrency.VND);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        paidAmountChangedBeforeLockReturns();

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(project.getPaid()).isEqualByComparingTo("50001000");
    }

    @Test
    void handlePayosWebhook_addsToThePaidAmountReloadedUnderTheLock() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        paidAmountChangedBeforeLockReturns();

        invoiceService.handlePayosWebhook(payload);

        assertThat(project.getPaid()).isEqualByComparingTo("1495");
    }

    @Test
    void confirmPayment_depositInvoice_updatesProjectPaidAndKeepsStatus() {
        Invoice invoice = pendingInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(project.getPaid()).isEqualByComparingTo("495");
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
    }

    @Test
    void confirmPayment_finalBalanceInvoice_keepsProjectActive() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING,
                new BigDecimal("995"));
        project.setPaid(new BigDecimal("495"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(project.getPaid()).isEqualByComparingTo("1490");
    }

    @Test
    void handlePayosWebhook_finalBalanceInvoice_keepsProjectActive() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING,
                new BigDecimal("995"));
        project.setPaid(new BigDecimal("495"));
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(project.getPaid()).isEqualByComparingTo("1490");
    }

    @Test
    void handlePayosWebhook_depositInvoice_keepsProjectStatus() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
    }

    private void paidAmountChangedBeforeLockReturns() {
        // another payment committed first: the locked reload brings in its total
        doAnswer(invocation -> {
            project.setPaid(new BigDecimal("1000"));
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
    }

    private Invoice pendingInvoice() {
        return buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
    }

    private Map<String, Object> stubWebhookFor(Invoice invoice) {
        Map<String, Object> payload = successPayload(123456L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(123456L, invoice.getAmount().longValue()));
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
        verifyNoInteractions(projectRepository, eventPublisher, projectActivityService);
    }

    // -------------------------------------------------------------------------
    // handlePayosWebhook: success code and amount checks (US-2)
    // -------------------------------------------------------------------------

    private static final long ORDER_CODE = 123456L;

    @ParameterizedTest
    @CsvSource({"01,00", "00,01", "01,01", "99,00", "00,99"})
    void handlePayosWebhook_nonSuccessCode_changesNothingAndReturns(String topCode, String dataCode) {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = Map.of("code", topCode, "orderCode", ORDER_CODE, "signature", "sig", "data", Map.of());
        WebhookData data = buildWebhookData(ORDER_CODE, 495L, dataCode);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(data);

        assertThatCode(() -> invoiceService.handlePayosWebhook(payload)).doesNotThrowAnyException();

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        verifyNoInteractions(invoiceRepository, projectRepository, eventPublisher,
                projectActivityService, entityManager);
    }

    @Test
    void handlePayosWebhook_missingTopLevelCode_isIgnored() {
        Map<String, Object> payload = Map.of("orderCode", ORDER_CODE, "signature", "sig", "data", Map.of());
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(ORDER_CODE, 495L));

        invoiceService.handlePayosWebhook(payload);

        verifyNoInteractions(invoiceRepository, projectRepository, eventPublisher, entityManager);
    }

    @Test
    void handlePayosWebhook_unknownOrderCode_doesNotLockOrWrite() {
        Map<String, Object> payload = successPayload(999L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(999L, 495L));
        when(invoiceRepository.findByPayosOrderCode(999L)).thenReturn(Optional.empty());

        invoiceService.handlePayosWebhook(payload);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(projectRepository, eventPublisher, projectActivityService, entityManager);
    }

    @Test
    void handlePayosWebhook_alreadyPaid_isNoOpWithoutSideEffects() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Map<String, Object> payload = stubWebhookFor(invoice);

        invoiceService.handlePayosWebhook(payload);

        assertNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({
            "495, 494",        // one less
            "495, 496",        // one more
            "495, 100",        // much less
            "495, 99999",      // much more
            "495, 0",
            "495.50, 495",     // rounds up to 496
            "495.49, 496",     // rounds down to 495
            "495.50, 497"
    })
    void handlePayosWebhook_amountMismatch_staysPendingAndWritesNothing(String invoiceAmount, long received) {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal(invoiceAmount));
        Map<String, Object> payload = successPayload(ORDER_CODE);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(ORDER_CODE, received));
        when(invoiceRepository.findByPayosOrderCode(ORDER_CODE)).thenReturn(Optional.of(invoice));

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getPaidAt()).isNull();
        assertNothingWritten();
        // the project row was locked and reloaded before the amount check
        verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
    }

    @ParameterizedTest
    @CsvSource({"495.50, 496", "495.49, 495", "495.00, 495"})
    void handlePayosWebhook_fractionalInvoiceAmountRoundedHalfUp_marksPaid(String invoiceAmount, long received) {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal(invoiceAmount));
        Map<String, Object> payload = successPayload(ORDER_CODE);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(ORDER_CODE, received));
        when(invoiceRepository.findByPayosOrderCode(ORDER_CODE)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        verify(invoiceRepository, times(1)).save(invoice);
        assertPaymentReceived(publishedEvent(), null, invoice.getAmount().toPlainString(), "VND");
    }

    @Test
    void handlePayosWebhook_matchingAmount_marksPaidOnceAfterLockAndUpdatesProject() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaidAt()).isNotNull();
        assertThat(project.getPaid()).isEqualByComparingTo("495");
        assertLockedBeforeWrites(invoice);
        verify(invoiceRepository, times(1)).save(invoice);
        verify(projectActivityService).record(eq(project), eq(customer), any());
    }

    @Test
    void handlePayosWebhook_repeatedSuccess_paysOnlyOnce() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);
        invoiceService.handlePayosWebhook(payload);

        assertThat(project.getPaid()).isEqualByComparingTo("495");
        verify(invoiceRepository, times(1)).save(invoice);
        verify(eventPublisher, times(1)).publishEvent(any(NotificationEvent.class));
    }

    @Test
    void handlePayosWebhook_missingSignature_throws400WithoutVerifyOrRepositories() {
        Map<String, Object> payload = Map.of("code", "00", "data", Map.of());

        assertInvalidWebhook(payload);

        verifyNoInteractions(payOsClient, webhooksService, invoiceRepository, projectRepository,
                eventPublisher, projectActivityService, entityManager);
    }

    @Test
    void handlePayosWebhook_emptyBody_throws400WithoutVerifyOrRepositories() {
        assertInvalidWebhook(Map.of());

        verifyNoInteractions(payOsClient, webhooksService, invoiceRepository, projectRepository,
                eventPublisher, projectActivityService, entityManager);
    }

    @Test
    void handlePayosWebhook_verifyThrowsRuntimeException_throws400AndWritesNothing() {
        Map<String, Object> payload = Map.of("code", "00", "signature", "sig", "data", Map.of());
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenThrow(new NullPointerException("boom"));

        assertInvalidWebhook(payload);

        verifyNoInteractions(invoiceRepository, projectRepository, eventPublisher, entityManager);
    }

    @Test
    void handlePayosWebhook_verifyReturnsNullData_throws400AndWritesNothing() {
        Map<String, Object> payload = Map.of("code", "00", "signature", "sig", "data", Map.of());
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(null);

        assertInvalidWebhook(payload);

        verifyNoInteractions(invoiceRepository, projectRepository, eventPublisher, entityManager);
    }

    private void assertInvalidWebhook(Map<String, Object> payload) {
        assertThatThrownBy(() -> invoiceService.handlePayosWebhook(payload))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_WEBHOOK_PAYLOAD);
    }

    private static Map<String, Object> successPayload(long orderCode) {
        return Map.of("code", "00", "orderCode", orderCode, "signature", "sig", "data", Map.of());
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
                .code("ORV-2025-0001")
                .name("Test Project")
                .type(ProjectType.WEBSITE)
                .step(ProjectStep.BUILD)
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
                .accountName("Orivo COMPANY")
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
        return buildWebhookData(orderCode, Long.valueOf(amount), "00");
    }

    private WebhookData buildWebhookData(long orderCode, Long amount, String code) {
        return WebhookData.builder()
                .orderCode(orderCode)
                .amount(amount)
                .description("INV-2025-0001")
                .accountNumber("0123456789")
                .reference("REF123")
                .transactionDateTime("2026-06-25 10:00:00")
                .currency("VND")
                .paymentLinkId("link-1")
                .code(code)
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

    // -------------------------------------------------------------------------
    // A paid final balance never changes the project status (US-123)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "COMPLETED"})
    void confirmPayment_finalBalance_publishesOnlyPaymentReceived(ProjectStatus before) {
        project.setStatus(before);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING,
                new BigDecimal("495"));
        User admin = buildUser(EMAIL, Role.ADMIN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(project.getStatus()).isEqualTo(before);
        assertOnlyPaymentReceived();
    }

    @Test
    void handlePayosWebhook_finalBalance_publishesOnlyPaymentReceived() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING,
                new BigDecimal("495"));
        invoice.setPayosOrderCode(123456L);
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertOnlyPaymentReceived();
    }

    private void assertOnlyPaymentReceived() {
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().types()).contains(NotificationType.PAYMENT_RECEIVED)
                .doesNotContain(NotificationType.PROJECT_STATUS_CHANGED);
    }

    // -------------------------------------------------------------------------
    // conversion, PayOS link and settlement (US-131)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "19.99, 26000, 519740",
            "0.01, 25450, 255",
            "1.01, 25450.5, 25705",
            "1.23, 25999.9999, 31980"
    })
    void createPayosPayment_usdInvoice_sendsRoundedVndAndStoresAmountAndRate(
            String usd, String rate, long vnd) {
        useProperties(rate, 1L, 9_999_999_999_999L);
        Invoice invoice = usdInvoice(usd);
        stubNewLink(invoice, 222L);

        PayOsPaymentResponse result = invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(sentRequest().getAmount()).isEqualTo(vnd);
        assertThat(invoice.getPayosAmount()).isEqualTo(vnd);
        assertThat(invoice.getPayosExchangeRate()).isEqualByComparingTo(rate);
        assertThat(invoice.getAmount()).isEqualByComparingTo(usd);
        assertThat(invoice.getPaymentCurrency()).isNull();
        assertThat(result.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(vnd));
        assertThat(result.getInvoiceAmount()).isEqualByComparingTo(usd);
        assertThat(result.getInvoiceCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(result.getExchangeRate()).isEqualByComparingTo(rate);
    }

    @Test
    void createPayosPayment_vndInvoice_storesAmountWithoutRate() {
        Invoice invoice = pendingInvoice();
        stubNewLink(invoice, 222L);

        PayOsPaymentResponse result = invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(invoice.getPayosAmount()).isEqualTo(495L);
        assertThat(invoice.getPayosExchangeRate()).isNull();
        assertThat(result.getExchangeRate()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = BudgetCurrency.class, names = {"VND", "USD", "EUR"})
    void createPayosPayment_globalProject_isRefusedBeforeTheCurrencyCheck(BudgetCurrency currency) {
        project.setCountry(CustomerCountry.GLOBAL);
        project.setBudgetCurrency(currency);
        when(invoiceRepository.findById(INVOICE_ID))
                .thenReturn(Optional.of(buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                        new BigDecimal("495"))));

        assertPayosRefused(ErrorCode.PAYMENT_METHOD_NOT_AVAILABLE);
    }

    @ParameterizedTest
    @CsvSource({"99", "1001", "0"})
    void createPayosPayment_amountOutsideLimits_isRejectedAndInvoiceUnchanged(String amount) {
        useProperties("26000", 100L, 1000L);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal(amount));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertPayosRefused(ErrorCode.PAYMENT_AMOUNT_OUT_OF_RANGE);

        assertThat(invoice.getPayosOrderCode()).isNull();
        assertThat(invoice.getPayosAmount()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"100", "1000"})
    void createPayosPayment_amountOnALimit_isAccepted(String amount) {
        useProperties("26000", 100L, 1000L);
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING,
                new BigDecimal(amount));
        stubNewLink(invoice, 222L);

        invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(invoice.getPayosAmount()).isEqualTo(Long.parseLong(amount));
    }

    @Test
    void createPayosPayment_usdLinkWithCurrentAmount_isReused() {
        Invoice invoice = usdInvoiceWithOpenLink(519_740L, "26000");
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        PayOsPaymentResponse result = invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(result.getOrderCode()).isEqualTo(111L);
        assertThat(result.getAmount()).isEqualByComparingTo("519740");
        assertThat(result.getExchangeRate()).isEqualByComparingTo("26000");
        verifyNoInteractions(payOsClient, eventPublisher);
    }

    @Test
    void createPayosPayment_rateChangedWithOpenLink_replacesItAndClosesTheOldOne() {
        useProperties("27000", 1L, 9_999_999_999_999L);
        Invoice invoice = usdInvoiceWithOpenLink(519_740L, "26000");
        stubNewLink(invoice, 222L);

        invoiceService.createPayosPayment(INVOICE_ID);

        assertThat(sentRequest().getAmount()).isEqualTo(539_730L);
        assertThat(invoice.getPayosAmount()).isEqualTo(539_730L);
        assertThat(invoice.getPayosExchangeRate()).isEqualByComparingTo("27000");
        verify(eventPublisher).publishEvent(
                new PayosLinkClosedEvent(INVOICE_ID, 111L, PayosLinkClosedEvent.LINK_REPLACED));
    }

    @Test
    void handlePayosWebhook_usdInvoice_matchesLinkAmountAndStoresVndWithLinkRate() {
        // the configured rate changed after the link was created
        useProperties("27000", 1L, 9_999_999_999_999L);
        Invoice invoice = usdInvoiceWithOpenLink(519_740L, "26000");
        Map<String, Object> payload = stubWebhook(invoice, 519_740L);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.VND);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("519740");
        assertThat(invoice.getExchangeRate()).isEqualByComparingTo("26000");
        assertThat(invoice.getAmount()).isEqualByComparingTo("19.99");
        assertThat(project.getPaid()).isEqualByComparingTo("19.99");
    }

    @ParameterizedTest
    @CsvSource({"20", "519739", "539730"})
    void handlePayosWebhook_usdInvoiceAmountMismatch_writesNothing(long received) {
        Invoice invoice = usdInvoiceWithOpenLink(519_740L, "26000");
        Map<String, Object> payload = stubWebhook(invoice, received);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getPaymentCurrency()).isNull();
        assertThat(invoice.getPaymentAmount()).isNull();
        assertThat(invoice.getExchangeRate()).isNull();
        assertNothingWritten();
    }

    @Test
    void handlePayosWebhook_linkWithoutStoredAmount_fallsBackToTheInvoiceAmount() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhook(invoice, 495L);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.VND);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("495");
        assertThat(invoice.getExchangeRate()).isNull();
    }

    @Test
    void confirmPayment_manual_storesInvoiceCurrencyAndAmountWithoutRate() {
        Invoice invoice = usdInvoice("19.99");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        InvoiceResponse result = invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("19.99");
        assertThat(invoice.getExchangeRate()).isNull();
        assertSettlement(result.getSettlement(), "MANUAL", BudgetCurrency.USD, "19.99", null, true);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "VIETNAM, VND, 495,    PAYOS_QR, VND, 495,    -",
            "VIETNAM, USD, 19.99,  PAYOS_QR, VND, 519740, 26000",
            "GLOBAL,  USD, 19.99,  SWIFT,    USD, 19.99,  -",
            "GLOBAL,  VND, 100000, SWIFT,    USD, 3.85,   26000"
    })
    void getAllInvoices_unpaidInvoice_returnsLiveQuote(CustomerCountry country, BudgetCurrency invoiceCurrency,
            String amount, String method, BudgetCurrency currency, String toPay, String rate) {
        project.setCountry(country);
        project.setBudgetCurrency(invoiceCurrency);
        when(invoiceRepository.findAll()).thenReturn(List.of(
                buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal(amount))));

        InvoiceSettlement settlement = invoiceService.getAllInvoices(null).get(0).getSettlement();

        assertSettlement(settlement, method, currency, toPay, rate, false);
    }

    @Test
    void getAllInvoices_paidInvoice_returnsStoredValuesNotTheCurrentRate() {
        useProperties("27000", 1L, 9_999_999_999_999L);
        Invoice invoice = usdInvoice("19.99");
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod("PAYOS_QR");
        invoice.setPaymentCurrency(BudgetCurrency.VND);
        invoice.setPaymentAmount(new BigDecimal("519740"));
        invoice.setExchangeRate(new BigDecimal("26000"));
        when(invoiceRepository.findAll()).thenReturn(List.of(invoice));

        InvoiceSettlement settlement = invoiceService.getAllInvoices(null).get(0).getSettlement();

        assertSettlement(settlement, "PAYOS_QR", BudgetCurrency.VND, "519740", "26000", true);
    }

    @ParameterizedTest
    @CsvSource({"PAID, VND", "CANCELLED, VND", "PENDING, EUR"})
    void getAllInvoices_notPayableOnline_hasNoSettlement(InvoiceStatus status, BudgetCurrency currency) {
        project.setBudgetCurrency(currency);
        when(invoiceRepository.findAll()).thenReturn(List.of(
                buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, status, new BigDecimal("495"))));

        assertThat(invoiceService.getAllInvoices(null).get(0).getSettlement()).isNull();
    }

    private static PaymentProperties paymentProperties(String rate, long min, long max) {
        return new PaymentProperties(new BigDecimal(rate), new BigDecimal("2"), new PaymentProperties.Payos(min, max));
    }

    private void useProperties(String rate, long min, long max) {
        ReflectionTestUtils.setField(invoiceService, "paymentProperties", paymentProperties(rate, min, max));
    }

    private Invoice usdInvoice(String amount) {
        project.setBudgetCurrency(BudgetCurrency.USD);
        return buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal(amount));
    }

    private Invoice usdInvoiceWithOpenLink(long vnd, String rate) {
        Invoice invoice = usdInvoice("19.99");
        invoice.setPayosOrderCode(111L);
        invoice.setPayosAmount(vnd);
        invoice.setPayosExchangeRate(new BigDecimal(rate));
        invoice.setPayosExpiredAt(JvmZone.utcNow().plusMinutes(10));
        return invoice;
    }

    private Map<String, Object> stubWebhook(Invoice invoice, long received) {
        Map<String, Object> payload = successPayload(111L);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(111L, received));
        when(invoiceRepository.findByPayosOrderCode(111L)).thenReturn(Optional.of(invoice));
        return payload;
    }

    private CreatePaymentLinkRequest sentRequest() {
        ArgumentCaptor<CreatePaymentLinkRequest> captor = ArgumentCaptor.forClass(CreatePaymentLinkRequest.class);
        verify(paymentRequestsService).create(captor.capture());
        return captor.getValue();
    }

    private void assertPayosRefused(ErrorCode code) {
        assertThatThrownBy(() -> invoiceService.createPayosPayment(INVOICE_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
        verifyNoInteractions(payOsClient, paymentRequestsService, eventPublisher);
        verify(invoiceRepository, never()).save(any());
    }

    private static void assertSettlement(InvoiceSettlement settlement, String method, BudgetCurrency currency,
            String amount, String rate, boolean fixed) {
        assertThat(settlement.method()).isEqualTo(method);
        assertThat(settlement.currency()).isEqualTo(currency);
        assertThat(settlement.amount()).isEqualByComparingTo(amount);
        if (rate == null) {
            assertThat(settlement.exchangeRate()).isNull();
        } else {
            assertThat(settlement.exchangeRate()).isEqualByComparingTo(rate);
        }
        assertThat(settlement.fixed()).isEqualTo(fixed);
    }

    // -------------------------------------------------------------------------
    // Change Request deposit invoices (US-30)
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_crDeposit_addsToPaidAndCrPaidOnceAndNeverCompletes() {
        Invoice invoice = crInvoice(InvoiceStatus.PENDING);
        project.setPaid(new BigDecimal("1000"));
        project.setCrPaid(new BigDecimal("100"));
        User admin = buildUser(EMAIL, Role.ADMIN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);
        assertAlreadyProcessed(() -> invoiceService.confirmPayment(INVOICE_ID));

        assertCrDepositApplied("1495", "595");
        verify(projectActivityService).record(project, admin,
                "Payment marked as paid outside the app for invoice INV-2025-0001 (CR-03)");
    }

    @Test
    void handlePayosWebhook_crDeposit_addsToPaidAndCrPaidOnceAndNeverCompletes() {
        Invoice invoice = crInvoice(InvoiceStatus.PENDING);
        project.setCrPaid(null);
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);
        invoiceService.handlePayosWebhook(payload);

        assertCrDepositApplied("495", "495");
        verify(projectActivityService).record(project, customer,
                "Invoice INV-2025-0001 (CR-03) paid via PayOS QR");
    }

    @Test
    void confirmPayment_projectInvoice_leavesCrPaidAndStillEmails() {
        Invoice invoice = pendingInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(project.getCrPaid()).isEqualByComparingTo("0");
        assertThat(publishedEvent().inAppOnly()).isFalse();
    }

    @Test
    void getMyInvoices_exposesChangeRequestIdAndCodeOnlyForCrInvoices() {
        Invoice cr = crInvoice(InvoiceStatus.PENDING);
        Invoice own = buildInvoice(INVOICE_ID_2, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, BigDecimal.TEN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of(cr, own));

        List<InvoiceResponse> result = invoiceService.getMyInvoices();

        assertThat(result.get(0).getChangeRequestId()).isEqualTo(cr.getChangeRequest().getId());
        assertThat(result.get(0).getChangeRequestCode()).isEqualTo("CR-03");
        assertThat(result.get(1).getChangeRequestId()).isNull();
        assertThat(result.get(1).getChangeRequestCode()).isNull();
    }

    private Invoice crInvoice(InvoiceStatus status) {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, status, new BigDecimal("495"));
        invoice.setChangeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(3).build());
        return invoice;
    }

    private void assertCrDepositApplied(String paid, String crPaid) {
        assertThat(project.getPaid()).isEqualByComparingTo(paid);
        assertThat(project.getCrPaid()).isEqualByComparingTo(crPaid);
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(publishedEvent().inAppOnly()).isTrue();
    }

    // -------------------------------------------------------------------------
    // cancelled invoices and link closing (US-125)
    // -------------------------------------------------------------------------

    private static final LocalDateTime CANCELLED_AT = LocalDateTime.of(2026, 12, 23, 2, 0);

    @Test
    void confirmPayment_cancelledInvoice_isRejectedAndNothingWritten() {
        Invoice invoice = cancelledInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        assertInvoiceCancelled(() -> invoiceService.confirmPayment(INVOICE_ID));

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
        assertNothingWritten();
    }

    @Test
    void confirmPayment_cancelledMeanwhile_isRejectedAfterTheLock() {
        Invoice invoice = pendingInvoice();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        cancelledByConcurrentRequest(invoice);

        assertInvoiceCancelled(() -> invoiceService.confirmPayment(INVOICE_ID));

        assertNothingWritten();
    }

    @Test
    void createPayosPayment_cancelledMeanwhile_isRejectedAfterTheLockWithoutPayOsCall() {
        Invoice invoice = pendingInvoice();
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        cancelledByConcurrentRequest(invoice);

        assertInvoiceCancelled(() -> invoiceService.createPayosPayment(INVOICE_ID));

        verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        verifyNoInteractions(payOsClient);
        assertNothingWritten();
    }

    @Test
    void createPayosPayment_replacedOpenLink_publishesCloseEventForTheOldCode() {
        Invoice invoice = pendingInvoice();
        invoice.setPayosOrderCode(111L);
        stubNewLink(invoice, 222L);

        invoiceService.createPayosPayment(INVOICE_ID);

        verify(eventPublisher).publishEvent(
                new PayosLinkClosedEvent(INVOICE_ID, 111L, PayosLinkClosedEvent.LINK_REPLACED));
        assertThat(invoice.getPayosOrderCode()).isEqualTo(222L);
    }

    @Test
    void createPayosPayment_expiredOldLink_publishesNoCloseEvent() {
        Invoice invoice = pendingInvoice();
        invoice.setPayosOrderCode(111L);
        invoice.setPayosExpiredAt(JvmZone.utcNow().minusMinutes(1));
        stubNewLink(invoice, 222L);

        invoiceService.createPayosPayment(INVOICE_ID);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void createPayosPayment_payOsFailure_keepsTheOldLinkOpen() {
        Invoice invoice = pendingInvoice();
        invoice.setPayosOrderCode(111L);
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any())).thenThrow(new vn.payos.exception.PayOSException("down"));

        assertThatThrownBy(() -> invoiceService.createPayosPayment(INVOICE_ID)).isInstanceOf(AppException.class);

        assertThat(invoice.getPayosOrderCode()).isEqualTo(111L);
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void handlePayosWebhook_cancelledInvoice_recordsPaymentAndAlertsAdminsOnly(boolean changeRequest) {
        Invoice invoice = cancelledInvoice();
        if (changeRequest) {
            invoice.setChangeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(3).build());
        }
        project.setStatus(ProjectStatus.CANCELLED);
        Map<String, Object> payload = stubWebhookFor(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);
        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("PAYOS_QR");
        assertThat(invoice.getPaidAt()).isNotNull();
        assertThat(invoice.getCancelledAt()).isEqualTo(CANCELLED_AT);
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.CANCELLED);
        assertThat(project.getPaid()).isEqualByComparingTo("495");
        if (changeRequest) {
            assertThat(project.getCrPaid()).isEqualByComparingTo("495");
        }
        verify(projectActivityService).record(project, customer, "Invoice INV-2025-0001"
                + (changeRequest ? " (CR-03)" : "") + " paid via PayOS QR after the invoice was cancelled");
        NotificationEvent event = publishedEvent();
        assertThat(event.types()).containsExactly(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL);
        assertThat(event.inAppOnly()).isFalse();
        verify(invoiceRepository).save(invoice);
    }

    @Test
    void handlePayosWebhook_cancelledWhileWaitingForTheLock_isTreatedAsPaidAfterCancel() {
        Invoice invoice = pendingInvoice();
        Map<String, Object> payload = stubWebhookFor(invoice);
        cancelledByConcurrentRequest(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(publishedEvent().types()).containsExactly(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL);
    }

    @Test
    void handlePayosWebhook_cancelledInvoiceWrongAmount_staysCancelled() {
        Invoice invoice = cancelledInvoice();
        Map<String, Object> payload = successPayload(ORDER_CODE);
        when(payOsClient.webhooks()).thenReturn(webhooksService);
        when(webhooksService.verify(payload)).thenReturn(buildWebhookData(ORDER_CODE, 1L));
        when(invoiceRepository.findByPayosOrderCode(ORDER_CODE)).thenReturn(Optional.of(invoice));

        invoiceService.handlePayosWebhook(payload);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
        assertNothingWritten();
    }

    @Test
    void getMyInvoiceStats_cancelledInvoicesAreNotDue() {
        Invoice paid = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice overdue = buildInvoice(INVOICE_ID_2, InvoiceKind.FINAL_BALANCE, InvoiceStatus.OVERDUE,
                new BigDecimal("100"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer))
                .thenReturn(List.of(paid, overdue, cancelledInvoice()));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getTotalPaid()).isEqualByComparingTo("495");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("100");
        assertThat(stats.getUpcomingCount()).isEqualTo(1);
        assertThat(stats.getTotalInvoices()).isEqualTo(3);
    }

    @Test
    void getMyInvoices_exposesCancelledAt() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(cancelledInvoice()));

        assertThat(invoiceService.getMyInvoices().get(0).getCancelledAt())
                .isEqualTo(Instant.parse("2026-12-23T02:00:00Z"));
    }

    private Invoice cancelledInvoice() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.CANCELLED,
                new BigDecimal("495"));
        invoice.setCancelledAt(CANCELLED_AT);
        return invoice;
    }

    private void cancelledByConcurrentRequest(Invoice invoice) {
        lenient().doAnswer(invocation -> {
            invoice.setStatus(InvoiceStatus.CANCELLED);
            invoice.setCancelledAt(CANCELLED_AT);
            return null;
        }).when(entityManager).refresh(invoice);
    }

    private void stubNewLink(Invoice invoice, long orderCode) {
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(payOsProperties.getReturnUrl()).thenReturn("http://localhost/success");
        when(payOsProperties.getCancelUrl()).thenReturn("http://localhost/cancel");
        when(payOsClient.paymentRequests()).thenReturn(paymentRequestsService);
        when(paymentRequestsService.create(any()))
                .thenReturn(buildPayosResponse(orderCode, "link", "https://pay", "qr"));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
    }

    private void assertInvoiceCancelled(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVOICE_CANCELLED);
    }

    // -------------------------------------------------------------------------
    // report a SWIFT transfer (US-132)
    // -------------------------------------------------------------------------

    private static final LocalDateTime REPORTED_AT = LocalDateTime.of(2026, 12, 23, 3, 0);

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "USD, PENDING, 19.99,  19.99, -",
            "USD, OVERDUE, 19.99,  19.99, -",
            "VND, PENDING, 100000, 3.85,  26000"
    })
    void reportTransfer_unpaidInvoiceOfGlobalProject_storesTheClaimAndStaysUnpaid(BudgetCurrency invoiceCurrency,
            InvoiceStatus status, String amount, String usd, String rate) {
        Invoice invoice = globalInvoice(invoiceCurrency, status, amount);
        invoice.setTransferRejectedAt(REPORTED_AT);
        invoice.setTransferRejectionReason("old");
        stubReport(invoice, true);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        LocalDateTime before = JvmZone.utcNow().minusSeconds(1);

        InvoiceResponse response = invoiceService.reportTransfer(INVOICE_ID);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.AWAITING_CONFIRMATION);
        assertThat(invoice.getPaymentMethod()).isEqualTo("SWIFT");
        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo(usd);
        if (rate == null) {
            assertThat(invoice.getExchangeRate()).isNull();
        } else {
            assertThat(invoice.getExchangeRate()).isEqualByComparingTo(rate);
        }
        assertThat(invoice.getTransferReportedAt()).isBetween(before, JvmZone.utcNow().plusSeconds(1));
        assertThat(invoice.getTransferRejectedAt()).isNull();
        assertThat(invoice.getTransferRejectionReason()).isNull();
        assertThat(invoice.getPaidAt()).isNull();
        assertThat(project.getPaid()).isEqualByComparingTo("0");
        verifyNoInteractions(projectRepository, payOsClient);
        assertThat(response.getStatus()).isEqualTo(InvoiceStatus.AWAITING_CONFIRMATION);
        assertThat(response.getTransferReportedAt()).isNotNull();
        assertSettlement(response.getSettlement(), "SWIFT", BudgetCurrency.USD, usd, rate, true);
        NotificationEvent event = publishedEvent();
        assertThat(event.types()).containsExactly(NotificationType.ADMIN_TRANSFER_REPORTED);
        assertThat(event.actorUserId()).isEqualTo(customer.getId());
        verify(projectActivityService).record(project, customer,
                "SWIFT transfer reported for invoice INV-2025-0001");
        InOrder order = inOrder(entityManager, invoiceRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(invoice);
        order.verify(invoiceRepository).save(invoice);
    }

    @Test
    void reportTransfer_pausedProject_isAccepted() {
        project.setStatus(ProjectStatus.PAUSED);
        Invoice invoice = globalInvoice(BudgetCurrency.USD, InvoiceStatus.PENDING, "10");
        stubReport(invoice, true);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        assertThat(invoiceService.reportTransfer(INVOICE_ID).getStatus())
                .isEqualTo(InvoiceStatus.AWAITING_CONFIRMATION);
    }

    @Test
    void reportTransfer_alreadyWaiting_returnsItWithoutWritingOrNotifying() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);

        InvoiceResponse response = invoiceService.reportTransfer(INVOICE_ID);

        assertThat(response.getStatus()).isEqualTo(InvoiceStatus.AWAITING_CONFIRMATION);
        assertThat(invoice.getTransferReportedAt()).isEqualTo(REPORTED_AT);
        assertNothingWritten();
        verifyNoInteractions(swiftSettingsRepository);
    }

    @Test
    void reportTransfer_secondSubmitLosingTheLock_writesNothing() {
        Invoice invoice = globalInvoice(BudgetCurrency.USD, InvoiceStatus.PENDING, "10");
        stubActorAndInvoice(invoice);
        afterReload(invoice, () -> invoice.setStatus(InvoiceStatus.AWAITING_CONFIRMATION));

        invoiceService.reportTransfer(INVOICE_ID);

        assertNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({"PAID, PAYMENT_ALREADY_PROCESSED", "CANCELLED, INVOICE_CANCELLED"})
    void reportTransfer_closedInvoice_isRejected(InvoiceStatus status, ErrorCode expected) {
        stubActorAndInvoice(globalInvoice(BudgetCurrency.USD, status, "10"));

        assertError(() -> invoiceService.reportTransfer(INVOICE_ID), expected);

        assertNothingWritten();
    }

    @Test
    void reportTransfer_cancelledWhileWaitingForTheLock_isRejected() {
        Invoice invoice = globalInvoice(BudgetCurrency.USD, InvoiceStatus.PENDING, "10");
        stubActorAndInvoice(invoice);
        cancelledByConcurrentRequest(invoice);

        assertInvoiceCancelled(() -> invoiceService.reportTransfer(INVOICE_ID));

        assertThat(invoice.getTransferReportedAt()).isNull();
        assertNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({
            "VIETNAM, USD, 10, true,  PAYMENT_METHOD_NOT_AVAILABLE",
            "VIETNAM, EUR, 10, false, PAYMENT_METHOD_NOT_AVAILABLE",
            "GLOBAL,  EUR, 10, false, PAYMENT_CURRENCY_NOT_SUPPORTED",
            "GLOBAL,  USD, 10, false, SWIFT_NOT_CONFIGURED",
            "GLOBAL,  VND, 1,  false, SWIFT_NOT_CONFIGURED",
            "GLOBAL,  VND, 1,  true,  PAYMENT_AMOUNT_OUT_OF_RANGE"
    })
    void reportTransfer_failedCheck_isRejectedInOrderAndWritesNothing(CustomerCountry country,
            BudgetCurrency currency, String amount, boolean configured, ErrorCode expected) {
        Invoice invoice = globalInvoice(currency, InvoiceStatus.PENDING, amount);
        project.setCountry(country);
        stubActorAndInvoice(invoice);
        lenient().when(swiftSettingsRepository.existsById(SwiftSettings.SINGLETON_ID)).thenReturn(configured);

        assertError(() -> invoiceService.reportTransfer(INVOICE_ID), expected);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertNothingWritten();
    }

    @Test
    void reportTransfer_unknownInvoice_throwsNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertError(() -> invoiceService.reportTransfer(INVOICE_ID_NOT_FOUND), ErrorCode.INVOICE_NOT_FOUND);
    }

    @Test
    void createPayosPayment_waitingInvoice_isRefused() {
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(waitingInvoice()));

        assertPayosRefused(ErrorCode.TRANSFER_AWAITING_CONFIRMATION);
    }

    // -------------------------------------------------------------------------
    // confirm or return a reported transfer (US-133)
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_waitingInvoice_keepsTheClaimedValuesWhateverTheRateIsNow() {
        useProperties("30000", 1L, 9_999_999_999_999L);
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("SWIFT");
        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("3.85");
        assertThat(invoice.getExchangeRate()).isEqualByComparingTo("26000");
        assertThat(invoice.getTransferReportedAt()).isEqualTo(REPORTED_AT);
        assertThat(invoice.getPaidAt()).isNotNull();
        assertThat(project.getPaid()).isEqualByComparingTo("100000");
        verify(projectRepository).save(project);
        verify(projectActivityService).record(project, customer,
                "SWIFT transfer confirmed for invoice INV-2025-0001");
        assertPaymentReceived(publishedEvent(), customer.getId(), "100000", "VND");
    }

    @Test
    void rejectTransfer_waitingInvoice_reopensItAndClearsTheClaim() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        LocalDateTime before = JvmZone.utcNow().minusSeconds(1);

        InvoiceResponse response = invoiceService.rejectTransfer(INVOICE_ID, "  No money arrived  ");

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getPaymentMethod()).isNull();
        assertThat(invoice.getPaymentCurrency()).isNull();
        assertThat(invoice.getPaymentAmount()).isNull();
        assertThat(invoice.getExchangeRate()).isNull();
        assertThat(invoice.getTransferReportedAt()).isNull();
        assertThat(invoice.getTransferRejectedAt()).isBetween(before, JvmZone.utcNow().plusSeconds(1));
        assertThat(invoice.getTransferRejectionReason()).isEqualTo("No money arrived");
        assertThat(project.getPaid()).isEqualByComparingTo("0");
        verifyNoInteractions(projectRepository);
        assertThat(response.getTransferRejectionReason()).isEqualTo("No money arrived");
        assertThat(response.getTransferRejectedAt()).isNotNull();
        assertSettlement(response.getSettlement(), "SWIFT", BudgetCurrency.USD, "3.85", "26000", false);
        NotificationEvent event = publishedEvent();
        assertThat(event.types()).containsExactly(NotificationType.TRANSFER_NOT_RECEIVED);
        assertThat(event.params()).containsEntry("reason", "No money arrived");
        assertThat(event.dedupKey(NotificationType.TRANSFER_NOT_RECEIVED))
                .isEqualTo("TRANSFER_NOT_RECEIVED:" + INVOICE_ID + ":" + REPORTED_AT);
        verify(projectActivityService).record(project, customer,
                "SWIFT transfer not received for invoice INV-2025-0001");
        InOrder order = inOrder(entityManager, invoiceRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(invoice);
        order.verify(invoiceRepository).save(invoice);
    }

    @ParameterizedTest
    @EnumSource(value = InvoiceStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "AWAITING_CONFIRMATION")
    void rejectTransfer_notWaiting_isRejected(InvoiceStatus status) {
        stubActorAndInvoice(globalInvoice(BudgetCurrency.USD, status, "10"));

        assertError(() -> invoiceService.rejectTransfer(INVOICE_ID, "reason"), ErrorCode.TRANSFER_NOT_REPORTED);

        assertNothingWritten();
    }

    @Test
    void rejectTransfer_confirmedWhileWaitingForTheLock_isRejected() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        paidByConcurrentRequest(invoice);

        assertError(() -> invoiceService.rejectTransfer(INVOICE_ID, "reason"), ErrorCode.TRANSFER_NOT_REPORTED);

        assertNothingWritten();
    }

    @Test
    void confirmPayment_returnedWhileWaitingForTheLock_isRecordedAsManual() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        afterReload(invoice, () -> {
            invoice.setStatus(InvoiceStatus.PENDING);
            invoice.setPaymentCurrency(null);
            invoice.setPaymentMethod(null);
            invoice.setExchangeRate(null);
            invoice.setTransferReportedAt(null);
        });

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getPaymentMethod()).isEqualTo("MANUAL");
        assertThat(invoice.getPaymentCurrency()).isEqualTo(BudgetCurrency.VND);
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("100000");
        assertThat(invoice.getExchangeRate()).isNull();
    }

    @Test
    void rejectTransfer_reasonAtTheLimitAfterTrimming_isAccepted() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.rejectTransfer(INVOICE_ID, "  " + "a".repeat(1000) + "  ");

        assertThat(invoice.getTransferRejectionReason()).hasSize(1000);
    }

    @ParameterizedTest
    @CsvSource({"0, ' '", "1001, ''"})
    void rejectTransfer_blankOrTooLongReason_isRejectedBeforeAnyRead(int length, String padding) {
        String reason = "a".repeat(length) + padding;

        assertThatThrownBy(() -> invoiceService.rejectTransfer(INVOICE_ID, reason))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(invoiceRepository, entityManager, eventPublisher);
    }

    @Test
    void claimReturnClaim_publishesTwoAdminAlertsWithDifferentDedupKeys() throws InterruptedException {
        Invoice invoice = globalInvoice(BudgetCurrency.USD, InvoiceStatus.PENDING, "10");
        stubReport(invoice, true);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.reportTransfer(INVOICE_ID);
        invoiceService.rejectTransfer(INVOICE_ID, "not found");
        Thread.sleep(5);
        invoiceService.reportTransfer(INVOICE_ID);

        ArgumentCaptor<NotificationEvent> events = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher, times(3)).publishEvent(events.capture());
        NotificationEvent first = events.getAllValues().get(0);
        NotificationEvent second = events.getAllValues().get(2);
        assertThat(second.types()).containsExactly(NotificationType.ADMIN_TRANSFER_REPORTED);
        assertThat(second.dedupKey(NotificationType.ADMIN_TRANSFER_REPORTED))
                .isNotEqualTo(first.dedupKey(NotificationType.ADMIN_TRANSFER_REPORTED));
    }

    @Test
    void getAllInvoices_withStatus_queriesOnlyThatStatus() {
        when(invoiceRepository.findByStatus(InvoiceStatus.AWAITING_CONFIRMATION))
                .thenReturn(List.of(waitingInvoice()));

        List<InvoiceResponse> result = invoiceService.getAllInvoices(InvoiceStatus.AWAITING_CONFIRMATION);

        assertThat(result).singleElement()
                .satisfies(r -> assertThat(r.getTransferReportedAt()).isEqualTo(Instant.parse("2026-12-23T03:00:00Z")));
        verify(invoiceRepository, never()).findAll();
    }

    // -------------------------------------------------------------------------
    // confirm on a cancelled invoice with a reported transfer (US-134)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void confirmPayment_cancelledWithReportedTransfer_marksPaidAndAlertsAdminsOnly(boolean changeRequest) {
        Invoice invoice = cancelledWaitingInvoice(changeRequest);
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaidAt()).isNotNull();
        assertThat(invoice.getCancelledAt()).isEqualTo(CANCELLED_AT);
        assertThat(invoice.getPaymentMethod()).isEqualTo("SWIFT");
        assertThat(invoice.getPaymentAmount()).isEqualByComparingTo("3.85");
        assertThat(invoice.getExchangeRate()).isEqualByComparingTo("26000");
        assertThat(invoice.getTransferReportedAt()).isEqualTo(REPORTED_AT);
        assertThat(project.getStatus()).isEqualTo(ProjectStatus.CANCELLED);
        assertThat(project.getPaid()).isEqualByComparingTo("100000");
        if (changeRequest) {
            assertThat(project.getCrPaid()).isEqualByComparingTo("100000");
        }
        verify(projectActivityService).record(project, customer, "SWIFT transfer confirmed for invoice INV-2025-0001"
                + (changeRequest ? " (CR-03)" : "") + " after the invoice was cancelled");
        NotificationEvent event = publishedEvent();
        assertThat(event.types()).containsExactly(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL);
        assertThat(event.actorUserId()).isNull();
        assertThat(event.inAppOnly()).isFalse();
    }

    @Test
    void confirmPayment_cancelledWithReportedTransfer_secondConfirmIsRejectedAndCountsOnce() {
        Invoice invoice = cancelledWaitingInvoice(false);
        stubActorAndInvoice(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.confirmPayment(INVOICE_ID);

        assertAlreadyProcessed(() -> invoiceService.confirmPayment(INVOICE_ID));
        assertThat(project.getPaid()).isEqualByComparingTo("100000");
        verify(invoiceRepository).save(invoice);
        publishedEvent();
    }

    @Test
    void confirmPayment_waitingInvoiceCancelledWhileWaitingForTheLock_isPaidAfterCancel() {
        Invoice invoice = waitingInvoice();
        stubActorAndInvoice(invoice);
        cancelledByConcurrentRequest(invoice);
        when(invoiceRepository.save(invoice)).thenReturn(invoice);

        invoiceService.confirmPayment(INVOICE_ID);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("SWIFT");
        assertThat(invoice.getCancelledAt()).isEqualTo(CANCELLED_AT);
        assertThat(publishedEvent().types()).containsExactly(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL);
    }

    @Test
    void confirmPayment_cancelledChangeRequestInvoiceWithoutReportedTransfer_isRejected() {
        Invoice invoice = cancelledInvoice();
        invoice.setChangeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(3).build());
        stubActorAndInvoice(invoice);

        assertInvoiceCancelled(() -> invoiceService.confirmPayment(INVOICE_ID));

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
        assertNothingWritten();
    }

    @Test
    void reportTransfer_cancelledInvoiceWithEarlierClaim_staysRejected() {
        Invoice invoice = cancelledWaitingInvoice(false);
        stubActorAndInvoice(invoice);

        assertInvoiceCancelled(() -> invoiceService.reportTransfer(INVOICE_ID));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
    }

    @Test
    void getMyInvoiceStats_awaitingConfirmationIsOutstandingNotPaid() {
        Invoice paid = buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice waiting = buildInvoice(INVOICE_ID_2, InvoiceKind.FINAL_BALANCE,
                InvoiceStatus.AWAITING_CONFIRMATION, new BigDecimal("995"));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findByProjectCustomer(customer)).thenReturn(List.of(paid, waiting));

        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();

        assertThat(stats.getTotalPaid()).isEqualByComparingTo("495");
        assertThat(stats.getUpcomingAmount()).isEqualByComparingTo("995");
        assertThat(stats.getUpcomingCount()).isEqualTo(1);
        assertCurrencyStats(stats, BudgetCurrency.VND, "495", "995");
    }

    private Invoice cancelledWaitingInvoice(boolean changeRequest) {
        Invoice invoice = waitingInvoice();
        invoice.setStatus(InvoiceStatus.CANCELLED);
        invoice.setCancelledAt(CANCELLED_AT);
        if (changeRequest) {
            invoice.setChangeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(3).build());
        }
        project.setStatus(ProjectStatus.CANCELLED);
        return invoice;
    }

    private Invoice globalInvoice(BudgetCurrency currency, InvoiceStatus status, String amount) {
        project.setCountry(CustomerCountry.GLOBAL);
        project.setBudgetCurrency(currency);
        return buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, status, new BigDecimal(amount));
    }

    private Invoice waitingInvoice() {
        Invoice invoice = globalInvoice(BudgetCurrency.VND, InvoiceStatus.AWAITING_CONFIRMATION, "100000");
        invoice.setPaymentMethod("SWIFT");
        invoice.setPaymentCurrency(BudgetCurrency.USD);
        invoice.setPaymentAmount(new BigDecimal("3.85"));
        invoice.setExchangeRate(new BigDecimal("26000"));
        invoice.setTransferReportedAt(REPORTED_AT);
        return invoice;
    }

    private void stubActorAndInvoice(Invoice invoice) {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
    }

    private void stubReport(Invoice invoice, boolean configured) {
        stubActorAndInvoice(invoice);
        when(swiftSettingsRepository.existsById(SwiftSettings.SINGLETON_ID)).thenReturn(configured);
    }

    /** Simulates another request committing before the locked reload of the invoice returns. */
    private void afterReload(Invoice invoice, Runnable change) {
        lenient().doAnswer(invocation -> {
            change.run();
            return null;
        }).when(entityManager).refresh(invoice);
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    // -------------------------------------------------------------------------
    // Period invoices (US-140)
    // -------------------------------------------------------------------------

    @Test
    void getInvoiceById_voidedPeriodInvoice_mapsProjectPeriodAndReason() {
        Invoice invoice = buildInvoice(INVOICE_ID, InvoiceKind.PERIOD, InvoiceStatus.CANCELLED,
                new BigDecimal("260000"));
        invoice.setPeriodStart(LocalDate.of(2026, 12, 1));
        invoice.setPeriodEnd(LocalDate.of(2026, 12, 15));
        invoice.setStoryPoints(5);
        invoice.setPointRate(new BigDecimal("52000"));
        invoice.setNote("Sprint 1");
        invoice.setCancelReason("Wrong points");
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        InvoiceResponse result = invoiceService.getInvoiceById(INVOICE_ID);

        assertThat(result.getProjectId()).isEqualTo(project.getId());
        assertThat(result.getCancelReason()).isEqualTo("Wrong points");
        assertThat(result.getPeriod().start()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(result.getPeriod().end()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(result.getPeriod().storyPoints()).isEqualTo(5);
        assertThat(result.getPeriod().pointRate()).isEqualByComparingTo("52000");
        assertThat(result.getPeriod().note()).isEqualTo("Sprint 1");
    }

    @Test
    void getInvoiceById_otherKind_hasNoPeriod() {
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(
                buildInvoice(INVOICE_ID, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"))));

        assertThat(invoiceService.getInvoiceById(INVOICE_ID).getPeriod()).isNull();
    }

    @Test
    void getInvoiceById_unknown_isNotFound() {
        assertThatThrownBy(() -> invoiceService.getInvoiceById(INVOICE_ID_NOT_FOUND))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVOICE_NOT_FOUND));
    }
}

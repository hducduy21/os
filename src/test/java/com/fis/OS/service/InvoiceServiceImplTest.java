package com.fis.OS.service;

import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.impl.InvoiceServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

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
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private InvoiceServiceImpl invoiceService;

    private static final String EMAIL = "customer@example.com";
    private User customer;
    private Project project;

    @BeforeEach
    void setUp() {
        customer = buildUser(1L, EMAIL, Role.CUSTOMER);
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
        Invoice inv = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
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
        Invoice i1 = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice i2 = buildInvoice(2L, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PAID, new BigDecimal("995"));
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
        Invoice paid = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice pending = buildInvoice(2L, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, new BigDecimal("995"));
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

    // -------------------------------------------------------------------------
    // payInvoice
    // -------------------------------------------------------------------------

    @Test
    void payInvoice_pendingInvoice_marksAsPaid() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        InvoiceResponse result = invoiceService.payInvoice(1L, req);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaymentMethod()).isEqualTo("bank_transfer");
        assertThat(invoice.getPaidAt()).isNotNull();
    }

    @Test
    void payInvoice_depositInvoice_updatesProjectPaid() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        project.setPaid(BigDecimal.ZERO);
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("credit_card");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        invoiceService.payInvoice(1L, req);

        assertThat(project.getPaid()).isEqualByComparingTo("495");
    }

    @Test
    void payInvoice_finalBalanceInvoice_marksProjectCompleted() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.FINAL_BALANCE, InvoiceStatus.PENDING, new BigDecimal("995"));
        project.setPaid(new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        invoiceService.payInvoice(1L, req);

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
    }

    @Test
    void payInvoice_alreadyPaid_throwsPaymentAlreadyProcessed() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.payInvoice(1L, new PayInvoiceRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    @Test
    void payInvoice_notFound_throwsInvoiceNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.payInvoice(999L, new PayInvoiceRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVOICE_NOT_FOUND);
    }

    @Test
    void payInvoice_sendsNotificationToUser() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        invoiceService.payInvoice(1L, req);

        verify(notificationService).createNotification(
                eq(customer), any(), any(), eq(NotificationKind.PAYMENT), any());
    }

    // -------------------------------------------------------------------------
    // getAllInvoices
    // -------------------------------------------------------------------------

    @Test
    void getAllInvoices_returnsAllInvoices() {
        Invoice i1 = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        Invoice i2 = buildInvoice(2L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("745"));
        when(invoiceRepository.findAll()).thenReturn(List.of(i1, i2));

        List<InvoiceResponse> result = invoiceService.getAllInvoices();

        assertThat(result).hasSize(2);
    }

    // -------------------------------------------------------------------------
    // confirmPayment
    // -------------------------------------------------------------------------

    @Test
    void confirmPayment_pendingInvoice_marksAsPaid() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        User admin = buildUser(2L, "admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        InvoiceResponse result = invoiceService.confirmPayment(1L);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getPaidAt()).isNotNull();
    }

    @Test
    void confirmPayment_alreadyPaid_throwsPaymentAlreadyProcessed() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PAID, new BigDecimal("495"));
        User admin = buildUser(2L, "admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> invoiceService.confirmPayment(1L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    @Test
    void confirmPayment_sendsNotificationToCustomer() {
        Invoice invoice = buildInvoice(1L, InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, new BigDecimal("495"));
        User admin = buildUser(2L, "admin@example.com", Role.ADMIN);
        var auth = new UsernamePasswordAuthenticationToken("admin@example.com", null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);

        when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(invoice)).thenReturn(invoice);
        when(projectRepository.save(project)).thenReturn(project);
        when(projectActivityRepository.save(any())).thenReturn(new ProjectActivity());

        invoiceService.confirmPayment(1L);

        verify(notificationService).createNotification(
                eq(customer), any(), any(), eq(NotificationKind.PAYMENT), any());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(Long id, String email, Role role) {
        return User.builder()
                .id(id)
                .email(email)
                .fullName("User " + id)
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject() {
        return Project.builder()
                .id(1L)
                .code("FIS-2025-0001")
                .name("Test Project")
                .type(ProjectType.MARKETING)
                .packageType(PackageType.STANDARD)
                .stage(ProjectStage.BUILD)
                .status(ProjectStatus.ACTIVE)
                .price(new BigDecimal("1490"))
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .build();
    }

    private Invoice buildInvoice(Long id, InvoiceKind kind, InvoiceStatus status, BigDecimal amount) {
        return Invoice.builder()
                .id(id)
                .invoiceNumber("INV-2025-" + String.format("%04d", id))
                .project(project)
                .kind(kind)
                .amount(amount)
                .status(status)
                .build();
    }
}

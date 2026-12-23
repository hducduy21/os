package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.ProjectBalanceInvoiceServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectBalanceInvoiceServiceImpl} (US-122).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectBalanceInvoiceServiceImplTest {

    @Mock
    private ProjectRowLock projectRowLock;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceNumberAllocator invoiceNumberAllocator;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private Clock clock;

    @InjectMocks
    private ProjectBalanceInvoiceServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();
    private Project project;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(Instant.parse("2026-12-23T02:00:00Z"));
        lenient().when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0007");
        project = Project.builder().id(projectId).status(ProjectStatus.ACTIVE).step(ProjectStep.HANDOVER)
                .price(new BigDecimal("3000")).budgetCurrency(BudgetCurrency.USD).build();
    }

    @Test
    void issueAtHandover_createsPendingInvoiceDueInThreeDaysAndNotifiesTheOwner() {
        stubInvoices(invoice(InvoiceKind.DEPOSIT, "900"));

        service.issueAtHandover(project);

        assertSavedInvoice("2100");
        verifyNoInteractions(projectActivityService, projectRowLock);
    }

    @Test
    void issueAtHandover_noDepositInvoice_billsTheFullPrice() {
        stubInvoices();

        service.issueAtHandover(project);

        assertSavedInvoice("3000");
    }

    @ParameterizedTest
    @CsvSource({"3000", "3500"})
    void issueAtHandover_nothingDue_createsNoInvoice(String deposit) {
        stubInvoices(invoice(InvoiceKind.DEPOSIT, deposit));

        service.issueAtHandover(project);

        assertNothingIssued();
    }

    @Test
    void issueAtHandover_noPrice_createsNoInvoice() {
        project.setPrice(null);
        stubInvoices();

        service.issueAtHandover(project);

        assertNothingIssued();
    }

    @Test
    void issueAtHandover_alreadyIssued_createsNoSecondInvoice() {
        stubInvoices(invoice(InvoiceKind.FINAL_BALANCE, "3000"));

        service.issueAtHandover(project);

        assertNothingIssued();
    }

    @Test
    void issue_checksUnderTheLockThenCreatesAndRecordsTheActivity() {
        User admin = User.builder().id(adminId).build();
        when(projectRowLock.lock(projectId)).thenReturn(project);
        stubInvoices(invoice(InvoiceKind.DEPOSIT, "900"));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));

        service.issue(projectId, adminId);

        assertSavedInvoice("2100");
        verify(projectActivityService).record(project, admin, "Balance invoice INV-2026-0007 issued");
        InOrder order = inOrder(projectRowLock, invoiceRepository);
        order.verify(projectRowLock).lock(projectId);
        order.verify(invoiceRepository).findByProjectIdAndChangeRequestIsNull(projectId);
        order.verify(invoiceRepository).save(any(Invoice.class));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "PAUSED"}, mode = EnumSource.Mode.EXCLUDE)
    void issue_notActive_isRejected(ProjectStatus status) {
        project.setStatus(status);
        when(projectRowLock.lock(projectId)).thenReturn(project);

        assertRejected(ErrorCode.PROJECT_NOT_ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "HANDOVER", mode = EnumSource.Mode.EXCLUDE)
    void issue_notAtHandover_isRejected(ProjectStep step) {
        project.setStep(step);
        when(projectRowLock.lock(projectId)).thenReturn(project);

        assertRejected(ErrorCode.INVALID_STEP);
    }

    @Test
    void issue_alreadyIssued_isRejected() {
        when(projectRowLock.lock(projectId)).thenReturn(project);
        stubInvoices(invoice(InvoiceKind.FINAL_BALANCE, "3000"));

        assertRejected(ErrorCode.BALANCE_INVOICE_EXISTS);
    }

    @Test
    void issue_noPrice_isRejected() {
        project.setPrice(null);
        when(projectRowLock.lock(projectId)).thenReturn(project);
        stubInvoices();

        assertRejected(ErrorCode.PROJECT_PRICE_MISSING);
    }

    @Test
    void issue_nothingDue_isRejected() {
        when(projectRowLock.lock(projectId)).thenReturn(project);
        stubInvoices(invoice(InvoiceKind.DEPOSIT, "3000"));

        assertRejected(ErrorCode.NO_BALANCE_DUE);
    }

    @Test
    void issue_unknownAdmin_isRejected() {
        when(projectRowLock.lock(projectId)).thenReturn(project);
        stubInvoices();
        when(userRepository.findById(adminId)).thenReturn(Optional.empty());

        assertRejected(ErrorCode.UNAUTHORIZED);
    }

    private void stubInvoices(Invoice... invoices) {
        when(invoiceRepository.findByProjectIdAndChangeRequestIsNull(projectId)).thenReturn(List.of(invoices));
    }

    private void assertSavedInvoice(String amount) {
        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(saved.capture());
        Invoice invoice = saved.getValue();
        assertThat(invoice.getInvoiceNumber()).isEqualTo("INV-2026-0007");
        assertThat(invoice.getProject()).isSameAs(project);
        assertThat(invoice.getKind()).isEqualTo(InvoiceKind.FINAL_BALANCE);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getAmount()).isEqualByComparingTo(amount);
        assertThat(invoice.getChangeRequest()).isNull();
        assertThat(invoice.getDueAt()).isEqualTo(LocalDateTime.of(2026, 12, 26, 2, 0));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(((NotificationEvent) event.getValue()).types()).containsExactly(NotificationType.INVOICE_CREATED);
    }

    @Test
    void issue_continuousProject_isWrongContractModel() {
        project.setContractType(ProjectContractType.CONTINUOUS);
        when(projectRowLock.lock(projectId)).thenReturn(project);

        assertRejected(ErrorCode.WRONG_CONTRACT_MODEL);
    }

    private void assertRejected(ErrorCode expected) {
        assertThatThrownBy(() -> service.issue(projectId, adminId))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
        assertNothingIssued();
    }

    private void assertNothingIssued() {
        verify(invoiceRepository, never()).save(any(Invoice.class));
        verifyNoInteractions(invoiceNumberAllocator, eventPublisher, projectActivityService);
    }

    private Invoice invoice(InvoiceKind kind, String amount) {
        return Invoice.builder().project(project).kind(kind).status(InvoiceStatus.PAID)
                .amount(new BigDecimal(amount)).build();
    }
}

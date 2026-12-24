package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.dto.request.PeriodInvoiceRequest;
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
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PeriodOverlapException;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.PeriodInvoiceServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PeriodInvoiceServiceImpl} (US-140).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class PeriodInvoiceServiceImplTest {

    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID INVOICE_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final LocalDate START = LocalDate.of(2026, 12, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 15);
    private static final Instant NOW = Instant.parse("2026-12-24T03:00:00Z");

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
    private EntityManager entityManager;

    private PeriodInvoiceServiceImpl service;
    private Project project;
    private final User admin = User.builder().id(ADMIN_ID).build();

    @BeforeEach
    void setUp() {
        service = new PeriodInvoiceServiceImpl(projectRowLock, invoiceRepository, invoiceNumberAllocator,
                userRepository, projectActivityService, eventPublisher, entityManager,
                Clock.fixed(NOW, ZoneOffset.UTC));
        project = Project.builder()
                .id(PROJECT_ID)
                .contractType(ProjectContractType.CONTINUOUS)
                .step(ProjectStep.BUILD)
                .status(ProjectStatus.ACTIVE)
                .budgetCurrency(BudgetCurrency.VND)
                .pointRate(new BigDecimal("52000.00"))
                .build();
    }

    private static PeriodInvoiceRequest request(boolean acceptOverlap) {
        return PeriodInvoiceRequest.builder().requestId(REQUEST_ID).periodStart(START.toString())
                .periodEnd(END.toString()).storyPoints(new BigDecimal("5")).note("Sprint 1")
                .acceptOverlap(acceptOverlap).build();
    }

    private void stubLock() {
        when(projectRowLock.lock(PROJECT_ID)).thenReturn(project);
    }

    private void stubSave() {
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice invoice = invocation.getArgument(0);
            invoice.setId(INVOICE_ID);
            return invoice;
        });
    }

    private void assertCreateRejected(ErrorCode code) {
        assertThatThrownBy(() -> service.create(PROJECT_ID, ADMIN_ID, request(false)))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator, projectActivityService, eventPublisher);
    }

    private NotificationEvent notification() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, org.mockito.Mockito.atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream().filter(NotificationEvent.class::isInstance)
                .map(NotificationEvent.class::cast).findFirst().orElseThrow();
    }

    // create

    @Test
    void create_valid_issuesPendingInvoiceOfPointsTimesRateDueInSevenDays() {
        stubLock();
        stubSave();

        UUID id = service.create(PROJECT_ID, ADMIN_ID, request(false));

        assertThat(id).isEqualTo(INVOICE_ID);
        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        Invoice invoice = captor.getValue();
        assertThat(invoice.getKind()).isEqualTo(InvoiceKind.PERIOD);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getAmount()).isEqualByComparingTo("260000");
        assertThat(invoice.getPointRate()).isEqualByComparingTo("52000");
        assertThat(invoice.getStoryPoints()).isEqualTo(5);
        assertThat(invoice.getPeriodStart()).isEqualTo(START);
        assertThat(invoice.getPeriodEnd()).isEqualTo(END);
        assertThat(invoice.getNote()).isEqualTo("Sprint 1");
        assertThat(invoice.getRequestId()).isEqualTo(REQUEST_ID);
        assertThat(invoice.getDueAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 3, 0));
        verify(projectActivityService).record(project, admin,
                "Period invoice INV-2026-0001 issued for 5 story points");
        assertThat(notification().types()).contains(NotificationType.INVOICE_CREATED);
        assertThat(notification().params()).containsEntry("invoiceKind", "PERIOD");
        InOrder order = inOrder(projectRowLock, invoiceRepository);
        order.verify(projectRowLock).lock(PROJECT_ID);
        order.verify(invoiceRepository).findByRequestId(REQUEST_ID);
        order.verify(invoiceRepository).findOverlappingPeriodInvoices(PROJECT_ID, START, END);
        order.verify(invoiceRepository).save(any());
    }

    @Test
    void create_invalidRequest_failsBeforeAnyLookup() {
        assertThatThrownBy(() -> service.create(PROJECT_ID, ADMIN_ID, new PeriodInvoiceRequest()))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(projectRowLock, invoiceRepository, eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE", "PAUSED", "CANCELLED", "COMPLETED"})
    void create_retryWithUsedRequestId_returnsFirstInvoiceWithoutWriting(ProjectStatus status) {
        project.setStatus(status);
        stubLock();
        when(invoiceRepository.findByRequestId(REQUEST_ID))
                .thenReturn(Optional.of(Invoice.builder().id(INVOICE_ID).project(project).build()));

        assertThat(service.create(PROJECT_ID, ADMIN_ID, request(false))).isEqualTo(INVOICE_ID);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator, projectActivityService, eventPublisher);
    }

    @Test
    void create_requestIdUsedOnAnotherProject_isDataConflict() {
        stubLock();
        when(invoiceRepository.findByRequestId(REQUEST_ID)).thenReturn(Optional.of(
                Invoice.builder().id(INVOICE_ID).project(Project.builder().id(UUID.randomUUID()).build()).build()));

        assertCreateRejected(ErrorCode.DATA_CONFLICT);
    }

    @ParameterizedTest
    @CsvSource({"PAUSED, PROJECT_PAUSED", "CANCELLED, PROJECT_NOT_ACTIVE", "COMPLETED, PROJECT_NOT_ACTIVE"})
    void create_projectNotActive_isRejected(ProjectStatus status, ErrorCode code) {
        project.setStatus(status);
        stubLock();

        assertCreateRejected(code);
    }

    @Test
    void create_fixedPriceProject_isWrongContractModel() {
        project.setContractType(ProjectContractType.FIXED_PRICE);
        stubLock();

        assertCreateRejected(ErrorCode.WRONG_CONTRACT_MODEL);
    }

    @ParameterizedTest
    @CsvSource({"REQUIREMENT_ANALYSIS", "CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_CONTRACT_GENERATING"})
    void create_beforeBuild_isInvalidStep(ProjectStep step) {
        project.setStep(step);
        stubLock();

        assertCreateRejected(ErrorCode.INVALID_STEP);
    }

    @Test
    void create_overlapNotAccepted_listsOverlappingInvoices() {
        stubLock();
        when(invoiceRepository.findOverlappingPeriodInvoices(PROJECT_ID, START, END)).thenReturn(List.of(
                Invoice.builder().invoiceNumber("INV-2026-0009").periodStart(END).periodEnd(END.plusDays(5)).build()));

        assertThatThrownBy(() -> service.create(PROJECT_ID, ADMIN_ID, request(false)))
                .isInstanceOfSatisfying(PeriodOverlapException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PERIOD_OVERLAP);
                    assertThat(e.getOverlap().invoices()).singleElement().satisfies(other -> {
                        assertThat(other.invoiceNumber()).isEqualTo("INV-2026-0009");
                        assertThat(other.periodStart()).isEqualTo(END);
                        assertThat(other.periodEnd()).isEqualTo(END.plusDays(5));
                    });
                });

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator, projectActivityService, eventPublisher);
    }

    @Test
    void create_overlapAccepted_skipsTheCheck() {
        stubLock();
        stubSave();

        service.create(PROJECT_ID, ADMIN_ID, request(true));

        verify(invoiceRepository, never()).findOverlappingPeriodInvoices(any(), any(), any());
        verify(invoiceRepository).save(any());
    }

    @Test
    void create_unknownAdmin_isUnauthorized() {
        stubLock();

        assertCreateRejected(ErrorCode.UNAUTHORIZED);
    }

    /** The row lock is simulated by a lock released at "commit", i.e. when create returns. */
    @Test
    void create_parallelSubmits_createOneInvoice() throws Exception {
        ReentrantLock rowLock = new ReentrantLock();
        AtomicReference<Invoice> stored = new AtomicReference<>();
        when(projectRowLock.lock(PROJECT_ID)).thenAnswer(invocation -> {
            rowLock.lock();
            return project;
        });
        when(invoiceRepository.findByRequestId(REQUEST_ID))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0001");
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice invoice = invocation.getArgument(0);
            invoice.setId(INVOICE_ID);
            stored.set(invoice);
            return invoice;
        });
        java.util.function.Supplier<UUID> submit = () -> {
            try {
                return service.create(PROJECT_ID, ADMIN_ID, request(false));
            } finally {
                rowLock.unlock();
            }
        };

        CompletableFuture<UUID> first = CompletableFuture.supplyAsync(submit);
        CompletableFuture<UUID> second = CompletableFuture.supplyAsync(submit);

        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(INVOICE_ID);
        assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(INVOICE_ID);
        verify(invoiceRepository, times(1)).save(any());
        verify(invoiceNumberAllocator, times(1)).next();
    }

    // void

    private Invoice stubVoid(InvoiceKind kind, InvoiceStatus status) {
        Invoice invoice = Invoice.builder().id(INVOICE_ID).invoiceNumber("INV-2026-0001").project(project)
                .kind(kind).status(status).amount(new BigDecimal("260000")).build();
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(projectRowLock.lock(PROJECT_ID)).thenReturn(project);
        return invoice;
    }

    private void assertVoidRejected(ErrorCode code) {
        assertThatThrownBy(() -> service.voidInvoice(INVOICE_ID, ADMIN_ID, "Wrong points"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE", "PAUSED", "CANCELLED", "COMPLETED"})
    void voidInvoice_pendingPeriod_cancelsInAnyProjectStatus(ProjectStatus status) {
        project.setStatus(status);
        Invoice invoice = stubVoid(InvoiceKind.PERIOD, InvoiceStatus.PENDING);
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));

        service.voidInvoice(INVOICE_ID, ADMIN_ID, "  Wrong points ");

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
        assertThat(invoice.getCancelledAt()).isEqualTo(LocalDateTime.of(2026, 12, 24, 3, 0));
        assertThat(invoice.getCancelReason()).isEqualTo("Wrong points");
        verify(invoiceRepository).save(invoice);
        verify(projectActivityService).record(project, admin, "Invoice INV-2026-0001 voided");
        NotificationEvent event = notification();
        assertThat(event.types()).containsExactly(NotificationType.INVOICE_VOIDED);
        assertThat(event.actorUserId()).isEqualTo(ADMIN_ID);
        assertThat(event.params()).containsEntry("reason", "Wrong points").containsEntry("currency", "VND");
        verify(eventPublisher, times(1)).publishEvent(any(Object.class));
        InOrder order = inOrder(projectRowLock, entityManager, invoiceRepository);
        order.verify(projectRowLock).lock(PROJECT_ID);
        order.verify(entityManager).refresh(invoice);
        order.verify(invoiceRepository).save(invoice);
    }

    @ParameterizedTest
    @CsvSource({"PAID, PAYMENT_ALREADY_PROCESSED", "CANCELLED, INVOICE_CANCELLED",
            "AWAITING_CONFIRMATION, TRANSFER_AWAITING_CONFIRMATION"})
    void voidInvoice_notPending_isRejected(InvoiceStatus status, ErrorCode code) {
        stubVoid(InvoiceKind.PERIOD, status);

        assertVoidRejected(code);
    }

    @ParameterizedTest
    @CsvSource({"DEPOSIT", "FINAL_BALANCE"})
    void voidInvoice_otherKind_isNotVoidable(InvoiceKind kind) {
        stubVoid(kind, InvoiceStatus.PENDING);

        assertVoidRejected(ErrorCode.INVOICE_NOT_VOIDABLE);
    }

    @Test
    void voidInvoice_paidWhileWaitingForTheLock_isRejected() {
        Invoice invoice = stubVoid(InvoiceKind.PERIOD, InvoiceStatus.PENDING);
        org.mockito.Mockito.doAnswer(invocation -> {
            invoice.setStatus(InvoiceStatus.PAID);
            return null;
        }).when(entityManager).refresh(invoice);

        assertVoidRejected(ErrorCode.PAYMENT_ALREADY_PROCESSED);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "600"}, nullValues = "NULL")
    void voidInvoice_openPayosLink_publishesLinkCloseAndKeepsLinkFields(Long expiresInSeconds) {
        Invoice invoice = stubVoid(InvoiceKind.PERIOD, InvoiceStatus.PENDING);
        invoice.setPayosOrderCode(123456L);
        invoice.setPayosExpiredAt(expiresInSeconds == null ? null : AppTime.nowUtc().plusSeconds(expiresInSeconds));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));

        service.voidInvoice(INVOICE_ID, ADMIN_ID, "Wrong points");

        verify(eventPublisher).publishEvent(
                new PayosLinkClosedEvent(INVOICE_ID, 123456L, PayosLinkClosedEvent.INVOICE_VOIDED));
        assertThat(invoice.getPayosOrderCode()).isEqualTo(123456L);
    }

    @Test
    void voidInvoice_expiredPayosLink_publishesNoLinkClose() {
        Invoice invoice = stubVoid(InvoiceKind.PERIOD, InvoiceStatus.PENDING);
        invoice.setPayosOrderCode(123456L);
        invoice.setPayosExpiredAt(AppTime.nowUtc().minusSeconds(1));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));

        service.voidInvoice(INVOICE_ID, ADMIN_ID, "Wrong points");

        verify(eventPublisher, times(1)).publishEvent(any(Object.class));
        assertThat(notification().types()).containsExactly(NotificationType.INVOICE_VOIDED);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void voidInvoice_blankReason_isAFieldError(String reason) {
        assertThatThrownBy(() -> service.voidInvoice(INVOICE_ID, ADMIN_ID, reason))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getFieldErrors()).containsOnlyKeys("reason"));
        verifyNoInteractions(invoiceRepository, projectRowLock, eventPublisher);
    }

    @Test
    void voidInvoice_tooLongReason_isAFieldError() {
        assertThatThrownBy(() -> service.voidInvoice(INVOICE_ID, ADMIN_ID, "a".repeat(1001)))
                .isInstanceOf(FieldValidationException.class);
        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void voidInvoice_unknownInvoice_isNotFound() {
        assertThatThrownBy(() -> service.voidInvoice(INVOICE_ID, ADMIN_ID, "Wrong points"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVOICE_NOT_FOUND));
        verifyNoInteractions(projectRowLock, eventPublisher);
    }
}

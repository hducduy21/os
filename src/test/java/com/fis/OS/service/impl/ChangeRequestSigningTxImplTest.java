package com.fis.OS.service.impl;

import com.fis.OS.dto.event.NotificationEvent;
import com.fis.OS.entity.ChangeRequest;
import com.fis.OS.entity.Invoice;
import com.fis.OS.entity.enums.InvoiceKind;
import com.fis.OS.entity.enums.InvoiceStatus;
import com.fis.OS.entity.enums.ProjectStage;
import com.fis.OS.repository.InvoiceRepository;
import com.fis.OS.service.InvoiceNumberAllocator;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.NotificationType;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ChangeRequestRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.ChangeRequestGuard;
import com.fis.OS.service.ProjectActivityService;
import com.fis.OS.service.ProjectStateMachine;
import com.fis.OS.service.SignOverlay;
import com.fis.OS.service.SignedPdfStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static com.fis.OS.service.impl.ChangeRequestActionFixture.assertError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ChangeRequestSigningTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestSigningTxImplTest {

    private static final byte[] PNG = {1, 2, 3};
    private static final String KEY = "cr/appendix.pdf";
    private static final ProjectStep SIGN = ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN;
    private static final ProjectStep VERIFY = ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;

    @Mock
    private ChangeRequestGuard guard;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceNumberAllocator invoiceNumberAllocator;
    @Mock
    private SignedPdfStore signedPdfStore;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private final User owner = ChangeRequestActionFixture.user();
    private ChangeRequestSigningTxImpl tx;

    @BeforeEach
    void setUp() {
        tx = new ChangeRequestSigningTxImpl(guard, changeRequestRepository, invoiceRepository,
                invoiceNumberAllocator, userRepository, new ProjectStateMachine(), signedPdfStore, activityService, eventPublisher,
                ChangeRequestActionFixture.CLOCK);
    }

    @Test
    void customerSign_signsThenUpdatesRecordActivityAndNotifiesAdmins() {
        ChangeRequest cr = ownerCr(SIGN);

        tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue");

        InOrder order = inOrder(signedPdfStore, changeRequestRepository);
        order.verify(signedPdfStore).signAt(KEY, new SignOverlay(PNG, "cus_sign_place",
                new SignOverlay.TextOverlay("sign_place", "Hue")));
        order.verify(changeRequestRepository).save(cr);
        assertThat(cr.getSignPlace()).isEqualTo("Hue");
        assertThat(cr.getCustomerSignedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getStep()).isEqualTo(VERIFY);
        verify(activityService).record(cr.getProject(), owner, "CR-01 appendix signed by customer");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.ADMIN_CR_CUSTOMER_SIGNED);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_GENERATING", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
                    "CONFIRM_CONTRACT_SIGNED"})
    void customerSign_wrongStepOrDoubleSubmit_writesNothing(ProjectStep step) {
        ChangeRequest cr = ownerCr(step);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue"), ErrorCode.INVALID_STEP);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" "})
    void customerSign_noAppendix_notFound(String key) {
        ChangeRequest cr = ownerCr(SIGN);
        cr.setAppendixFileKey(key);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue"), ErrorCode.APPENDIX_NOT_FOUND);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class,
            names = {"FORBIDDEN_ACCESS", "PROJECT_CANCELLED", "CHANGE_REQUEST_CLOSED"})
    void customerSign_guardRejection_writesNothing(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForOwner(id, owner.getId())).thenThrow(new AppException(code));

        assertError(() -> tx.customerSign(id, owner.getId(), PNG, "Hue"), code);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @Test
    void customerSign_placeholderMissing_passesThroughAndWritesNothing() {
        assertSigningFailure(new AppException(ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND),
                ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND);
    }

    @Test
    void customerSign_missingObject_mapsToAppendixNotFound() {
        assertSigningFailure(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND), ErrorCode.APPENDIX_NOT_FOUND);
    }

    @Test
    void customerSign_runtimeFailure_mapsToSigningFailed() {
        assertSigningFailure(new IllegalStateException("boom"), ErrorCode.CONTRACT_SIGNING_FAILED);
    }

    @Test
    void verifyIdentity_firstTime_recordsWithoutStepChangeOrNotification() {
        ChangeRequest cr = adminCr(VERIFY);
        User admin = ChangeRequestActionFixture.user();
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));

        assertThat(tx.verifyIdentity(cr.getId(), admin.getId())).isTrue();

        assertThat(cr.getIdentityVerifiedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getIdentityVerifiedBy()).isSameAs(admin);
        assertThat(cr.getStep()).isEqualTo(VERIFY);
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), admin, "CR-01 identity verified by FIS");
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void verifyIdentity_completedProject_proceeds() {
        ChangeRequest cr = adminCr(VERIFY);
        cr.getProject().setStatus(ProjectStatus.COMPLETED);
        User admin = ChangeRequestActionFixture.user();
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));

        assertThat(tx.verifyIdentity(cr.getId(), admin.getId())).isTrue();
    }

    @Test
    void verifyIdentity_repeat_keepsFirstVerifierAndWritesNothing() {
        ChangeRequest cr = adminCr(VERIFY);
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusDays(1));

        assertThat(tx.verifyIdentity(cr.getId(), UUID.randomUUID())).isFalse();

        assertThat(cr.getIdentityVerifiedAt()).isEqualTo(ChangeRequestActionFixture.NOW.minusDays(1));
        assertNothingWritten();
        verifyNoInteractions(userRepository);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_SIGNED"})
    void verifyIdentity_wrongStep_rejected(ProjectStep step) {
        ChangeRequest cr = adminCr(step);

        assertError(() -> tx.verifyIdentity(cr.getId(), UUID.randomUUID()), ErrorCode.INVALID_STEP);

        assertNothingWritten();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000001"})
    void verifyIdentity_adminGone_unauthorized(UUID adminId) {
        ChangeRequest cr = adminCr(VERIFY);

        assertError(() -> tx.verifyIdentity(cr.getId(), adminId), ErrorCode.UNAUTHORIZED);

        assertNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"PROJECT_CANCELLED", "CHANGE_REQUEST_CLOSED"})
    void verifyIdentity_frozenOrClosed_rejected(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForAdmin(id)).thenThrow(new AppException(code));

        assertError(() -> tx.verifyIdentity(id, UUID.randomUUID()), code);

        assertNothingWritten();
    }

    @Test
    void fisSign_signsMovesToBuildAndIssuesOneDepositInvoice() {
        ChangeRequest cr = verifiedCr("500.00");
        User admin = admin();
        ProjectStage projectStage = cr.getProject().getStage();
        ProjectStep projectStep = cr.getProject().getStep();
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0007");

        tx.fisSign(cr.getId(), admin.getId(), PNG);

        InOrder order = inOrder(signedPdfStore, changeRequestRepository, invoiceRepository, activityService);
        order.verify(signedPdfStore).signAt(KEY, SignOverlay.image(PNG, "fis_sign_place"));
        order.verify(changeRequestRepository).save(cr);
        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        order.verify(invoiceRepository).save(saved.capture());
        order.verify(activityService).record(cr.getProject(), admin, "CR-01 appendix signed by FIS");
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_SIGNED);
        assertThat(cr.getStage()).isEqualTo(ProjectStage.BUILD);
        assertThat(cr.getFisSignedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getFisSignedBy()).isSameAs(admin);
        assertThat(cr.getProject().getStage()).isEqualTo(projectStage);
        assertThat(cr.getProject().getStep()).isEqualTo(projectStep);
        Invoice invoice = saved.getValue();
        assertThat(invoice.getInvoiceNumber()).isEqualTo("INV-2026-0007");
        assertThat(invoice.getProject()).isSameAs(cr.getProject());
        assertThat(invoice.getChangeRequest()).isSameAs(cr);
        assertThat(invoice.getKind()).isEqualTo(InvoiceKind.DEPOSIT);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(invoice.getAmount()).isEqualByComparingTo("500.00");
        assertThat(invoice.getDueAt()).isEqualTo(ChangeRequestActionFixture.NOW.plusDays(15));
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.INVOICE_CREATED);
        assertThat(event.getValue().inAppOnly()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "0.00"})
    void fisSign_withoutDeposit_signsButIssuesNoInvoice(String deposit) {
        ChangeRequest cr = verifiedCr(deposit);
        User admin = admin();

        tx.fisSign(cr.getId(), admin.getId(), PNG);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_SIGNED);
        verify(activityService).record(cr.getProject(), admin, "CR-01 appendix signed by FIS");
        verifyNoInteractions(invoiceRepository, invoiceNumberAllocator, eventPublisher);
    }

    @Test
    void fisSign_existingDepositInvoice_createsNoSecondOne() {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(cr.getId(), InvoiceKind.DEPOSIT))
                .thenReturn(Optional.of(Invoice.builder().build()));

        tx.fisSign(cr.getId(), admin.getId(), PNG);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator, eventPublisher);
    }

    @Test
    void fisSign_doubleSubmit_issuesExactlyOneInvoice() {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        when(invoiceNumberAllocator.next()).thenReturn("INV-1");
        tx.fisSign(cr.getId(), admin.getId(), PNG);

        assertError(() -> tx.fisSign(cr.getId(), admin.getId(), PNG), ErrorCode.INVALID_STEP);

        verify(invoiceRepository, times(1)).save(any());
        verify(signedPdfStore, times(1)).signAt(anyString(), any(SignOverlay.class));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_SIGNED"})
    void fisSign_wrongStep_writesNothing(ProjectStep step) {
        ChangeRequest cr = adminCr(step);

        assertError(() -> tx.fisSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.INVALID_STEP);

        assertNoFisSign();
    }

    @Test
    void fisSign_identityNotVerified_storeNeverCalledAndNothingChanged() {
        ChangeRequest cr = adminCr(VERIFY);

        assertError(() -> tx.fisSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.IDENTITY_NOT_VERIFIED);

        assertThat(cr.getStep()).isEqualTo(VERIFY);
        assertThat(cr.getFisSignedAt()).isNull();
        assertNoFisSign();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" "})
    void fisSign_noAppendix_notFound(String key) {
        ChangeRequest cr = verifiedCr("500");
        cr.setAppendixFileKey(key);

        assertError(() -> tx.fisSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.APPENDIX_NOT_FOUND);

        assertNoFisSign();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000001"})
    void fisSign_adminGone_unauthorized(UUID adminId) {
        ChangeRequest cr = verifiedCr("500");

        assertError(() -> tx.fisSign(cr.getId(), adminId, PNG), ErrorCode.UNAUTHORIZED);

        assertNoFisSign();
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"PROJECT_CANCELLED", "CHANGE_REQUEST_CLOSED"})
    void fisSign_frozenOrWithdrawn_rejected(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForAdmin(id)).thenThrow(new AppException(code));

        assertError(() -> tx.fisSign(id, UUID.randomUUID(), PNG), code);

        assertNoFisSign();
    }

    @ParameterizedTest
    @CsvSource({"SIGN_PLACEHOLDER_NOT_FOUND, SIGN_PLACEHOLDER_NOT_FOUND",
            "STORAGE_OBJECT_NOT_FOUND, APPENDIX_NOT_FOUND"})
    void fisSign_signingFailure_writesNothing(ErrorCode thrown, ErrorCode expected) {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        doThrow(new AppException(thrown)).when(signedPdfStore).signAt(anyString(), any(SignOverlay.class));

        assertError(() -> tx.fisSign(cr.getId(), admin.getId(), PNG), expected);

        assertThat(cr.getStep()).isEqualTo(VERIFY);
        assertThat(cr.getFisSignedAt()).isNull();
        assertNothingWritten();
        verifyNoInteractions(invoiceRepository, invoiceNumberAllocator);
    }

    private ChangeRequest verifiedCr(String deposit) {
        ChangeRequest cr = adminCr(VERIFY);
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusHours(1));
        cr.setDeposit(deposit == null ? null : new BigDecimal(deposit));
        return cr;
    }

    private User admin() {
        User admin = ChangeRequestActionFixture.user();
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        return admin;
    }

    private void assertNoFisSign() {
        assertNothingWritten();
        verifyNoInteractions(signedPdfStore, invoiceRepository, invoiceNumberAllocator);
    }

    private void assertSigningFailure(RuntimeException failure, ErrorCode expected) {
        ChangeRequest cr = ownerCr(SIGN);
        doThrow(failure).when(signedPdfStore).signAt(anyString(), any(SignOverlay.class));

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue"), expected);

        assertThat(cr.getStep()).isEqualTo(SIGN);
        assertThat(cr.getCustomerSignedAt()).isNull();
        assertNothingWritten();
    }

    private void assertNothingWritten() {
        verifyNoInteractions(changeRequestRepository, activityService, eventPublisher);
    }

    private ChangeRequest ownerCr(ProjectStep step) {
        ChangeRequest cr = cr(step);
        when(guard.lockForOwner(cr.getId(), owner.getId())).thenReturn(cr);
        return cr;
    }

    private ChangeRequest adminCr(ProjectStep step) {
        ChangeRequest cr = cr(step);
        when(guard.lockForAdmin(cr.getId())).thenReturn(cr);
        return cr;
    }

    private ChangeRequest cr(ProjectStep step) {
        ChangeRequest cr = ChangeRequestActionFixture.changeRequest(owner, step);
        cr.setAppendixFileKey(KEY);
        return cr;
    }
}

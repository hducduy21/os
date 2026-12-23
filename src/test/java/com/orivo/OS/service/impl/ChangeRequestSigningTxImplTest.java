package com.orivo.OS.service.impl;

import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.service.SigningDocument;
import com.orivo.OS.service.SignatureEvidenceRecorder;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.IdentityVerificationInput;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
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

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.assertError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ChangeRequestSigningTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestSigningTxImplTest {

    private static final byte[] PNG = {1, 2, 3};
    private static final String CODE = "123456";
    private static final ClientInfo CLIENT = ClientInfo.of("203.0.113.1", "JUnit");
    private static final String SHA = "d".repeat(64);
    private static final String KEY = "cr/appendix.pdf";
    private static final ProjectStep SIGN = ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN;
    private static final ProjectStep VERIFY = ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;

    private static final ProjectStep ORIVO = ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN;
    private static final IdentityVerificationInput INPUT =
            new IdentityVerificationInput(IdentityVerificationMethod.VIDEO_CALL, "checked the ID card", 2);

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
    @Mock
    private SigningCodeTx signingCodeTx;
    @Mock
    private SignatureEvidenceRecorder evidenceRecorder;

    private final User owner = ChangeRequestActionFixture.user();
    private ChangeRequestSigningTxImpl tx;

    @BeforeEach
    void setUp() {
        tx = new ChangeRequestSigningTxImpl(guard, changeRequestRepository, invoiceRepository,
                invoiceNumberAllocator, userRepository, new ProjectStateMachine(), signedPdfStore, activityService, eventPublisher,
                ChangeRequestActionFixture.CLOCK, signingCodeTx, evidenceRecorder);
    }

    @Test
    void customerSign_signsThenUpdatesRecordEvidenceActivityAndNotifiesAdmins() {
        ChangeRequest cr = verified(ownerCr(SIGN));
        cr.setAppendixRevision(2);
        cr.setIdentityVerificationMethod(IdentityVerificationMethod.VIDEO_CALL);
        SigningDocument document = new SigningDocument(cr.getProject().getId(), cr.getId(), 2, KEY);
        SigningOtp otp = usableCode(document);
        SignedPdfStore.SignedPdf hashes = new SignedPdfStore.SignedPdf(SHA, "e".repeat(64));
        when(signedPdfStore.signAt(eq(KEY), anyString(), any(SignOverlay.class), eq(SHA))).thenReturn(hashes);

        tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT);

        InOrder order = inOrder(signedPdfStore, changeRequestRepository, evidenceRecorder);
        ArgumentCaptor<String> signedKey = ArgumentCaptor.forClass(String.class);
        order.verify(signedPdfStore).signAt(eq(KEY), signedKey.capture(), eq(new SignOverlay(PNG, "cus_sign_place",
                new SignOverlay.TextOverlay("sign_place", "Hue"))), eq(SHA));
        order.verify(changeRequestRepository).save(cr);
        ArgumentCaptor<SignatureEvidenceRecorder.Verification> verification =
                ArgumentCaptor.forClass(SignatureEvidenceRecorder.Verification.class);
        order.verify(evidenceRecorder).record(eq(otp), eq(cr.getProject().getCustomer()), eq(CLIENT),
                eq(ChangeRequestActionFixture.NOW), eq(document), eq(signedKey.getValue()), eq(hashes),
                verification.capture());
        assertThat(verification.getValue().method()).isEqualTo(IdentityVerificationMethod.VIDEO_CALL);
        assertThat(verification.getValue().verifiedAt()).isEqualTo(cr.getIdentityVerifiedAt());
        assertNewKey(cr, signedKey.getValue());
        assertThat(cr.getSignPlace()).isEqualTo("Hue");
        assertThat(cr.getCustomerSignedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getStep()).isEqualTo(ORIVO);
        verify(activityService).record(cr.getProject(), owner, "CR-01 appendix signed by customer");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.ADMIN_CR_CUSTOMER_SIGNED);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"SIGN_CODE_EXPIRED", "SIGN_CODE_VOID"})
    void customerSign_expiredOrVoidedCode_writesNothing(ErrorCode code) {
        ChangeRequest cr = verified(ownerCr(SIGN));
        when(signingCodeTx.requireUsable(any(), eq(owner.getId()), eq(CODE))).thenThrow(new AppException(code));

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), code);

        assertThat(cr.getStep()).isEqualTo(SIGN);
        assertThat(cr.getCustomerSignedAt()).isNull();
        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @Test
    void customerSign_secondParallelSubmit_signsAndRecordsEvidenceOnce() {
        // the second request gets the CR lock only after the first committed, so it sees the new step
        ChangeRequest cr = verified(ownerCr(SIGN));
        usableCode(new SigningDocument(cr.getProject().getId(), cr.getId(), cr.getAppendixRevision(), KEY));
        when(signedPdfStore.signAt(eq(KEY), anyString(), any(SignOverlay.class), eq(SHA)))
                .thenReturn(new SignedPdfStore.SignedPdf(SHA, SHA));
        tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT),
                ErrorCode.INVALID_STEP);

        verify(signedPdfStore, times(1)).signAt(anyString(), anyString(), any(SignOverlay.class), anyString());
        verify(evidenceRecorder, times(1)).record(any(), any(), any(), any(), any(), any(), any(), any());
        verify(changeRequestRepository, times(1)).save(cr);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_GENERATING", "CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN",
                    "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void customerSign_wrongStepOrDoubleSubmit_writesNothing(ProjectStep step) {
        ChangeRequest cr = ownerCr(step);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), ErrorCode.INVALID_STEP);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" "})
    void customerSign_noAppendix_notFound(String key) {
        ChangeRequest cr = verified(ownerCr(SIGN));
        cr.setAppendixFileKey(key);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), ErrorCode.APPENDIX_NOT_FOUND);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class,
            names = {"FORBIDDEN_ACCESS", "PROJECT_CANCELLED", "CHANGE_REQUEST_CLOSED"})
    void customerSign_guardRejection_writesNothing(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForOwner(id, owner.getId())).thenThrow(new AppException(code));

        assertError(() -> tx.customerSign(id, owner.getId(), PNG, "Hue", CODE, CLIENT), code);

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

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
            "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN"})
    void customerSign_identityNotVerified_rejectedAndNothingChanged(ProjectStep step) {
        ChangeRequest cr = ownerCr(step);

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), ErrorCode.IDENTITY_NOT_VERIFIED);

        assertThat(cr.getStep()).isEqualTo(step);
        assertThat(cr.getCustomerSignedAt()).isNull();
        assertThat(cr.getAppendixFileKey()).isEqualTo(KEY);
        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @Test
    void customerSign_alreadySigned_rejected() {
        ChangeRequest cr = verified(ownerCr(SIGN));
        cr.setCustomerSignedAt(ChangeRequestActionFixture.NOW.minusHours(1));

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), ErrorCode.INVALID_STEP);

        assertNothingWritten();
        verifyNoInteractions(signedPdfStore);
    }

    @Test
    void verifyIdentity_firstTime_recordsMovesToCustomerSignAndNotifiesOwner() {
        ChangeRequest cr = revisionTwo(adminCr(VERIFY));
        User admin = admin();

        assertThat(tx.verifyIdentity(cr.getId(), admin.getId(), INPUT)).isTrue();

        assertThat(cr.getIdentityVerifiedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getIdentityVerifiedBy()).isSameAs(admin);
        assertThat(cr.getIdentityVerificationMethod()).isEqualTo(IdentityVerificationMethod.VIDEO_CALL);
        assertThat(cr.getIdentityVerificationNote()).isEqualTo("checked the ID card");
        assertThat(cr.getStep()).isEqualTo(SIGN);
        verify(changeRequestRepository).save(cr);
        verify(activityService).record(cr.getProject(), admin, "CR-01 identity verified by Orivo");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.CR_IDENTITY_VERIFIED);
        assertThat(event.getValue().actorUserId()).isEqualTo(admin.getId());
    }

    @Test
    void verifyIdentity_customerAlreadySigned_movesToOrivoSignWithoutAskingToSign() {
        ChangeRequest cr = revisionTwo(adminCr(VERIFY));
        cr.setCustomerSignedAt(ChangeRequestActionFixture.NOW.minusDays(1));
        User admin = admin();

        assertThat(tx.verifyIdentity(cr.getId(), admin.getId(), INPUT)).isTrue();

        assertThat(cr.getStep()).isEqualTo(ORIVO);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void verifyIdentity_completedProject_proceeds() {
        ChangeRequest cr = revisionTwo(adminCr(VERIFY));
        cr.getProject().setStatus(ProjectStatus.COMPLETED);
        User admin = admin();

        assertThat(tx.verifyIdentity(cr.getId(), admin.getId(), INPUT)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void verifyIdentity_otherRevision_documentChanged(int currentRevision) {
        ChangeRequest cr = adminCr(VERIFY);
        cr.setAppendixRevision(currentRevision);

        assertError(() -> tx.verifyIdentity(cr.getId(), UUID.randomUUID(), INPUT), ErrorCode.DOCUMENT_CHANGED);

        assertThat(cr.getIdentityVerifiedAt()).isNull();
        assertThat(cr.getStep()).isEqualTo(VERIFY);
        assertNothingWritten();
    }

    @Test
    void verifyIdentity_repeat_keepsFirstRecordAndWritesNothing() {
        ChangeRequest cr = revisionTwo(adminCr(SIGN));
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusDays(1));
        cr.setIdentityVerificationMethod(IdentityVerificationMethod.IN_PERSON);
        cr.setIdentityVerificationNote("first");

        assertThat(tx.verifyIdentity(cr.getId(), UUID.randomUUID(), INPUT)).isFalse();

        assertThat(cr.getIdentityVerifiedAt()).isEqualTo(ChangeRequestActionFixture.NOW.minusDays(1));
        assertThat(cr.getIdentityVerificationMethod()).isEqualTo(IdentityVerificationMethod.IN_PERSON);
        assertThat(cr.getIdentityVerificationNote()).isEqualTo("first");
        assertNothingWritten();
        verifyNoInteractions(userRepository);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_GENERATING",
            "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void verifyIdentity_wrongStep_rejected(ProjectStep step) {
        ChangeRequest cr = revisionTwo(adminCr(step));

        assertError(() -> tx.verifyIdentity(cr.getId(), UUID.randomUUID(), INPUT), ErrorCode.INVALID_STEP);

        assertNothingWritten();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000001"})
    void verifyIdentity_adminGone_unauthorized(UUID adminId) {
        ChangeRequest cr = revisionTwo(adminCr(VERIFY));

        assertError(() -> tx.verifyIdentity(cr.getId(), adminId, INPUT), ErrorCode.UNAUTHORIZED);

        assertNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class,
            names = {"PROJECT_CANCELLED", "PROJECT_PAUSED", "CHANGE_REQUEST_CLOSED"})
    void verifyIdentity_frozenOrClosed_rejected(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForAdmin(id)).thenThrow(new AppException(code));

        assertError(() -> tx.verifyIdentity(id, UUID.randomUUID(), INPUT), code);

        assertNothingWritten();
    }

    @Test
    void orivoSign_signsMovesToBuildAndIssuesOneDepositInvoice() {
        ChangeRequest cr = verifiedCr("500.00");
        User admin = admin();
        ProjectStep projectStep = cr.getProject().getStep();
        when(invoiceNumberAllocator.next()).thenReturn("INV-2026-0007");

        tx.orivoSign(cr.getId(), admin.getId(), PNG);

        InOrder order = inOrder(signedPdfStore, changeRequestRepository, invoiceRepository, activityService);
        ArgumentCaptor<String> signedKey = ArgumentCaptor.forClass(String.class);
        order.verify(signedPdfStore).signAt(eq(KEY), signedKey.capture(),
                eq(SignOverlay.image(PNG, "orivo_sign_place")), isNull());
        order.verify(changeRequestRepository).save(cr);
        assertNewKey(cr, signedKey.getValue());
        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        order.verify(invoiceRepository).save(saved.capture());
        order.verify(activityService).record(cr.getProject(), admin, "CR-01 appendix signed by Orivo");
        assertThat(cr.getStep()).isEqualTo(ProjectStep.BUILD);
        assertThat(cr.getOrivoSignedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getOrivoSignedBy()).isSameAs(admin);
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
    void orivoSign_withoutDeposit_signsButIssuesNoInvoice(String deposit) {
        ChangeRequest cr = verifiedCr(deposit);
        User admin = admin();

        tx.orivoSign(cr.getId(), admin.getId(), PNG);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.BUILD);
        verify(activityService).record(cr.getProject(), admin, "CR-01 appendix signed by Orivo");
        verifyNoInteractions(invoiceRepository, invoiceNumberAllocator, eventPublisher);
    }

    @Test
    void orivoSign_existingDepositInvoice_createsNoSecondOne() {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(cr.getId(), InvoiceKind.DEPOSIT))
                .thenReturn(Optional.of(Invoice.builder().build()));

        tx.orivoSign(cr.getId(), admin.getId(), PNG);

        verify(invoiceRepository, never()).save(any());
        verifyNoInteractions(invoiceNumberAllocator, eventPublisher);
    }

    @Test
    void orivoSign_doubleSubmit_issuesExactlyOneInvoice() {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        when(invoiceNumberAllocator.next()).thenReturn("INV-1");
        tx.orivoSign(cr.getId(), admin.getId(), PNG);

        assertError(() -> tx.orivoSign(cr.getId(), admin.getId(), PNG), ErrorCode.INVALID_STEP);

        verify(invoiceRepository, times(1)).save(any());
        verify(signedPdfStore, times(1)).signAt(anyString(), anyString(), any(SignOverlay.class), isNull());
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void orivoSign_wrongStep_writesNothing(ProjectStep step) {
        ChangeRequest cr = adminCr(step);

        assertError(() -> tx.orivoSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.INVALID_STEP);

        assertNoOrivoSign();
    }

    @Test
    void orivoSign_identityNotVerified_storeNeverCalledAndNothingChanged() {
        ChangeRequest cr = adminCr(VERIFY);

        assertError(() -> tx.orivoSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.IDENTITY_NOT_VERIFIED);

        assertThat(cr.getStep()).isEqualTo(VERIFY);
        assertThat(cr.getOrivoSignedAt()).isNull();
        assertNoOrivoSign();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" "})
    void orivoSign_noAppendix_notFound(String key) {
        ChangeRequest cr = verifiedCr("500");
        cr.setAppendixFileKey(key);

        assertError(() -> tx.orivoSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.APPENDIX_NOT_FOUND);

        assertNoOrivoSign();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000001"})
    void orivoSign_adminGone_unauthorized(UUID adminId) {
        ChangeRequest cr = verifiedCr("500");

        assertError(() -> tx.orivoSign(cr.getId(), adminId, PNG), ErrorCode.UNAUTHORIZED);

        assertNoOrivoSign();
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"PROJECT_CANCELLED", "PROJECT_PAUSED", "CHANGE_REQUEST_CLOSED"})
    void orivoSign_frozenOrWithdrawn_rejected(ErrorCode code) {
        UUID id = UUID.randomUUID();
        when(guard.lockForAdmin(id)).thenThrow(new AppException(code));

        assertError(() -> tx.orivoSign(id, UUID.randomUUID(), PNG), code);

        assertNoOrivoSign();
    }

    @ParameterizedTest
    @CsvSource({"SIGN_PLACEHOLDER_NOT_FOUND, SIGN_PLACEHOLDER_NOT_FOUND",
            "STORAGE_OBJECT_NOT_FOUND, APPENDIX_NOT_FOUND"})
    void orivoSign_signingFailure_writesNothing(ErrorCode thrown, ErrorCode expected) {
        ChangeRequest cr = verifiedCr("500");
        User admin = admin();
        doThrow(new AppException(thrown)).when(signedPdfStore).signAt(anyString(), anyString(), any(SignOverlay.class), isNull());

        assertError(() -> tx.orivoSign(cr.getId(), admin.getId(), PNG), expected);

        assertThat(cr.getStep()).isEqualTo(ORIVO);
        assertThat(cr.getOrivoSignedAt()).isNull();
        assertThat(cr.getAppendixFileKey()).isEqualTo(KEY);
        assertNothingWritten();
        verifyNoInteractions(invoiceRepository, invoiceNumberAllocator);
    }

    @Test
    void orivoSign_legacyVerificationStep_stillMovesToBuild() {
        ChangeRequest cr = verifiedCr("0");
        cr.setStep(VERIFY);
        User admin = admin();

        tx.orivoSign(cr.getId(), admin.getId(), PNG);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.BUILD);
    }

    @Test
    void orivoSign_customerNotSigned_rejected() {
        ChangeRequest cr = verified(adminCr(ORIVO));

        assertError(() -> tx.orivoSign(cr.getId(), UUID.randomUUID(), PNG), ErrorCode.INVALID_STEP);

        assertNoOrivoSign();
    }

    private static ChangeRequest verified(ChangeRequest cr) {
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusHours(1));
        return cr;
    }

    private static ChangeRequest revisionTwo(ChangeRequest cr) {
        cr.setAppendixRevision(INPUT.documentRevision());
        return cr;
    }

    private static void assertNewKey(ChangeRequest cr, String signedKey) {
        assertThat(signedKey).isNotEqualTo(KEY).matches("project/" + cr.getProject().getId()
                + "/change-requests/" + cr.getId() + "/appendix/[0-9a-f-]{36}\\.pdf");
        assertThat(cr.getAppendixFileKey()).isEqualTo(signedKey);
    }

    private ChangeRequest verifiedCr(String deposit) {
        ChangeRequest cr = adminCr(ORIVO);
        cr.setCustomerSignedAt(ChangeRequestActionFixture.NOW.minusHours(2));
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusHours(1));
        cr.setDeposit(deposit == null ? null : new BigDecimal(deposit));
        return cr;
    }

    private User admin() {
        User admin = ChangeRequestActionFixture.user();
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        return admin;
    }

    private void assertNoOrivoSign() {
        assertNothingWritten();
        verifyNoInteractions(signedPdfStore, invoiceRepository, invoiceNumberAllocator);
    }

    private void assertSigningFailure(RuntimeException failure, ErrorCode expected) {
        ChangeRequest cr = verified(ownerCr(SIGN));
        usableCode(new SigningDocument(cr.getProject().getId(), cr.getId(), cr.getAppendixRevision(), KEY));
        doThrow(failure).when(signedPdfStore).signAt(anyString(), anyString(), any(SignOverlay.class), eq(SHA));

        assertError(() -> tx.customerSign(cr.getId(), owner.getId(), PNG, "Hue", CODE, CLIENT), expected);

        assertThat(cr.getStep()).isEqualTo(SIGN);
        assertThat(cr.getCustomerSignedAt()).isNull();
        assertThat(cr.getAppendixFileKey()).isEqualTo(KEY);
        assertNothingWritten();
        verifyNoInteractions(evidenceRecorder);
    }

    private SigningOtp usableCode(SigningDocument document) {
        SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).sourceSha256(SHA).build();
        when(signingCodeTx.requireUsable(document, owner.getId(), CODE)).thenReturn(otp);
        return otp;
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

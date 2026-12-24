package com.orivo.OS.service.impl;

import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.service.SignatureEvidenceRecorder;
import com.orivo.OS.service.SigningDocument;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.IdentityVerificationInput;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ContractSigningTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractSigningTxImplTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String KEY = "project/" + ID + "/contract/contract.pdf";
    private static final byte[] PNG = {1, 2, 3};
    private static final String PLACE = "Da Nang";
    private static final ProjectStep AWAITING = ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN;

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SignedPdfStore signedPdfStore;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private EntityManager entityManager;
    @Mock
    private SigningCodeTx signingCodeTx;
    @Mock
    private SignatureEvidenceRecorder evidenceRecorder;

    private static final String CODE = "123456";
    private static final String SOURCE_SHA = "a".repeat(64);
    private static final ClientInfo CLIENT = ClientInfo.of("203.0.113.9", "JUnit");
    private final SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).sourceSha256(SOURCE_SHA).build();

    private final User owner = user();
    private ContractSigningTxImpl tx;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T17:30:00Z"), ZoneOffset.UTC);
        tx = newTx(clock);
        lenient().when(signingCodeTx.requireUsable(any(), any(), any())).thenReturn(otp);
    }

    @Test
    void customerSign_success_signsThenUpdatesRecordStepActivityAndPublishesCustomerSigned() {
        Project project = verified(AWAITING);
        Contract contract = record(KEY, LocalDateTime.now());
        contract.setContractNumber("FP-2026-0001");

        tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT);

        assertThat(contract.getSignPlace()).isEqualTo(PLACE);
        assertThat(project.getCustomerSignedAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 17, 30));
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN);
        ArgumentCaptor<String> signedKey = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(entityManager, contractRepository, signedPdfStore, projectRepository,
                eventPublisher);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(contract);
        order.verify(signedPdfStore).signAt(eq(KEY), signedKey.capture(), eq(new SignOverlay(PNG, "cus_sign_place",
                new SignOverlay.TextOverlay("sign_place", PLACE))), eq(SOURCE_SHA));
        order.verify(contractRepository).save(contract);
        order.verify(projectRepository).save(project);
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        order.verify(eventPublisher).publishEvent(captor.capture());
        NotificationEvent event = captor.getValue();
        assertThat(event.types()).containsExactly(NotificationType.ADMIN_CUSTOMER_SIGNED);
        assertThat(event.projectId()).isEqualTo(ID);
        assertThat(event.invoiceId()).isNull();
        assertThat(event.actorUserId()).isEqualTo(owner.getId());
        assertThat(event.params()).isEqualTo(Map.of("contractNumber", "FP-2026-0001"));
        assertThat(event.dedupKey(NotificationType.ADMIN_CUSTOMER_SIGNED)).isEqualTo("ADMIN_CUSTOMER_SIGNED:" + ID);
        Mockito.verify(projectActivityService).record(project, owner, "Customer signed the contract");
        verifyNoMoreInteractions(eventPublisher);
        // admin recipients are resolved after commit by the dispatcher, not here
        verifyNoInteractions(userRepository);
        // the record points to the new object, never to the unsigned one
        assertNewKey(signedKey.getValue());
        assertThat(contract.getFileKey()).isEqualTo(signedKey.getValue());
    }

    @Test
    void customerSign_commitFailsAfterUpload_oldObjectIsNeverTheTarget() {
        verified(AWAITING);
        record(KEY, LocalDateTime.now());
        when(projectRepository.save(any())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT))
                .isInstanceOf(IllegalStateException.class);

        Mockito.verify(signedPdfStore, never()).signAt(anyString(), eq(KEY), any(), any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void customerSign_twoSignings_useDifferentKeys() {
        verified(AWAITING);
        record(KEY, LocalDateTime.now());
        tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT);
        verified(AWAITING);
        record(KEY, LocalDateTime.now());
        tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        Mockito.verify(signedPdfStore, times(2)).signAt(eq(KEY), keys.capture(), any(), eq(SOURCE_SHA));
        assertThat(keys.getAllValues()).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void customerSign_identityNotVerified_rejected(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        record(KEY, LocalDateTime.now());

        assertError(owner.getId(), ErrorCode.IDENTITY_NOT_VERIFIED);
        assertUnchanged(project, step);
    }

    @Test
    void customerSign_alreadySigned_invalidStep() {
        Project project = verified(AWAITING);
        project.setCustomerSignedAt(LocalDateTime.now());

        assertError(owner.getId(), ErrorCode.INVALID_STEP);
        verifyNothingWritten();
    }

    @Test
    void customerSign_doubleSubmit_secondRejectedWithoutSecondOverlayOrEvent() {
        verified(AWAITING);
        record(KEY, LocalDateTime.now());

        tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT);
        assertError(owner.getId(), ErrorCode.INVALID_STEP);

        Mockito.verify(signedPdfStore).signAt(any(), any(), any(), any());
        Mockito.verify(eventPublisher).publishEvent(any(NotificationEvent.class));
    }

    @Test
    void customerSign_unknownProject_notFound() {
        when(projectRepository.findById(ID)).thenReturn(Optional.empty());

        assertError(owner.getId(), ErrorCode.PROJECT_NOT_FOUND);
        verifyNothingWritten();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "00000000-0000-0000-0000-000000000001")
    void customerSign_notOwner_forbidden(UUID actor) {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);

        assertError(actor, ErrorCode.FORBIDDEN_ACCESS);
        assertUnchanged(project, AWAITING);
    }

    @Test
    void customerSign_projectWithoutCustomer_forbidden() {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);
        project.setCustomer(null);

        assertError(owner.getId(), ErrorCode.FORBIDDEN_ACCESS);
        verifyNothingWritten();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void customerSign_notActive_rejected(ProjectStatus status) {
        Project project = project(status, AWAITING);

        assertError(owner.getId(), ErrorCode.PROJECT_NOT_ACTIVE);
        assertUnchanged(project, AWAITING);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void customerSign_wrongStep_rejected(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);

        assertError(owner.getId(), ErrorCode.INVALID_STEP);
        assertUnchanged(project, step);
    }

    @Test
    void customerSign_noRecord_contractNotFound() {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.empty());

        assertError(owner.getId(), ErrorCode.CONTRACT_NOT_FOUND);
        assertUnchanged(project, AWAITING);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void customerSign_recordWithoutFile_contractNotFound(String key) {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);
        record(key, LocalDateTime.now());

        assertError(owner.getId(), ErrorCode.CONTRACT_NOT_FOUND);
        assertUnchanged(project, AWAITING);
    }

    @Test
    void customerSign_signerInfoNotSubmitted_rejected() {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);
        Contract contract = record(KEY, null);

        assertError(owner.getId(), ErrorCode.SIGNER_INFO_REQUIRED);
        assertThat(contract.getSignPlace()).isNull();
        assertUnchanged(project, AWAITING);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class,
            names = {"SIGN_PLACEHOLDER_NOT_FOUND", "INVALID_SIGN_PLACE", "CONTRACT_SIGNING_FAILED"})
    void customerSign_signingAppError_propagatedAndNothingWritten(ErrorCode code) {
        assertSigningFailure(new AppException(code), code);
    }

    @Test
    void customerSign_storageObjectMissing_contractNotFound() {
        assertSigningFailure(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND), ErrorCode.CONTRACT_NOT_FOUND);
    }

    @Test
    void customerSign_unexpectedSigningError_signingFailed() {
        assertSigningFailure(new IllegalStateException("boom"), ErrorCode.CONTRACT_SIGNING_FAILED);
    }

    private static final ProjectStep VERIFYING = ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION;
    private static final String NOTE = "Checked ID card 012345678901 on a video call";
    private static final int REVISION = 3;

    @Test
    void verifyIdentity_first_storesRecordMovesToCustomerSignAndNotifiesOwnerWithoutNote() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        Contract contract = submitted();
        contract.setContractNumber("FP-2026-0001");
        User admin = user();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));

        boolean recorded = verify(ADMIN_ID);

        assertThat(recorded).isTrue();
        assertThat(project.getIdentityVerifiedAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 17, 30));
        assertThat(project.getIdentityVerifiedBy()).isSameAs(admin);
        assertThat(project.getIdentityVerificationMethod()).isEqualTo(IdentityVerificationMethod.VIDEO_CALL);
        assertThat(project.getIdentityVerificationNote()).isEqualTo(NOTE);
        assertThat(project.getIdentityVerificationResult()).isNull();
        assertThat(project.getStep()).isEqualTo(AWAITING);
        InOrder order = inOrder(entityManager, projectRepository);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(contract);
        order.verify(projectRepository).save(project);
        // exact text: neither method nor note reaches the activity feed, which the owner reads
        Mockito.verify(projectActivityService).record(project, admin, "Identity verified by Orivo");
        verifyNoMoreInteractions(projectActivityService);
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        Mockito.verify(eventPublisher).publishEvent(captor.capture());
        NotificationEvent event = captor.getValue();
        assertThat(event.types()).containsExactly(NotificationType.IDENTITY_VERIFIED);
        assertThat(event.actorUserId()).isEqualTo(admin.getId());
        assertThat(event.params()).isEqualTo(Map.of("contractNumber", "FP-2026-0001"));
        assertThat(event.dedupKey(NotificationType.IDENTITY_VERIFIED))
                .isEqualTo("IDENTITY_VERIFIED:" + ID + ":" + REVISION);
        assertThat(event.toString()).doesNotContain(NOTE).doesNotContain("VIDEO_CALL");
        verifyNoInteractions(signedPdfStore);
    }

    @Test
    void verifyIdentity_legacyCustomerSigned_movesToOrivoSignWithoutNotification() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        project.setCustomerSignedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        submitted();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));

        assertThat(verify(ADMIN_ID)).isTrue();

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN);
        assertThat(project.getIdentityVerificationNote()).isEqualTo(NOTE);
        verifyNoInteractions(eventPublisher, signedPdfStore);
    }

    @Test
    void verifyIdentity_nanosecondClock_storesMicrosecondValueReturnedAsIs() {
        // BUG-083: the first response must carry the same microsecond value Postgres stores
        Clock nanoClock = Clock.fixed(Instant.parse("2026-12-16T02:34:46.368336680Z"), ZoneOffset.UTC);
        tx = newTx(nanoClock);
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        submitted();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));

        verify(ADMIN_ID);

        assertThat(project.getIdentityVerifiedAt()).isEqualTo(LocalDateTime.of(2026, 12, 16, 2, 34, 46, 368_336_000));
        assertThat(AppTime.toInstant(project.getIdentityVerifiedAt()))
                .isEqualTo(Instant.parse("2026-12-16T02:34:46.368336Z"));
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN",
            "CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "BUILD"})
    void verifyIdentity_alreadyVerified_keepsFirstRecordNoWrite(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        submitted();
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 8, 0);
        User firstAdmin = user();
        project.setIdentityVerifiedAt(first);
        project.setIdentityVerifiedBy(firstAdmin);
        project.setIdentityVerificationMethod(IdentityVerificationMethod.IN_PERSON);
        project.setIdentityVerificationNote("first");

        assertThat(verify(ADMIN_ID)).isFalse();

        assertThat(project.getIdentityVerifiedAt()).isEqualTo(first);
        assertThat(project.getIdentityVerifiedBy()).isSameAs(firstAdmin);
        assertThat(project.getIdentityVerificationMethod()).isEqualTo(IdentityVerificationMethod.IN_PERSON);
        assertThat(project.getIdentityVerificationNote()).isEqualTo("first");
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(projectActivityService, eventPublisher, userRepository);
    }

    @Test
    void verifyIdentity_twiceInARow_secondKeepsFirstRecord() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        submitted();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));

        assertThat(verify(ADMIN_ID)).isTrue();
        LocalDateTime at = project.getIdentityVerifiedAt();
        assertThat(verify(ADMIN_ID)).isFalse();

        assertThat(project.getIdentityVerifiedAt()).isEqualTo(at);
        Mockito.verify(projectRepository, times(1)).save(project);
        Mockito.verify(projectActivityService, times(1)).record(any(), any(), any());
        Mockito.verify(eventPublisher, times(1)).publishEvent(any(NotificationEvent.class));
    }

    @Test
    void verifyIdentity_noRecord_signerInfoRequired() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.empty());

        assertVerifyError(ADMIN_ID, ErrorCode.SIGNER_INFO_REQUIRED);

        assertNotVerified(project, VERIFYING);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void verifyIdentity_signerInfoNotSubmitted_requiredBeforeStepCheck(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        record(KEY, null);

        assertVerifyError(ADMIN_ID, ErrorCode.SIGNER_INFO_REQUIRED);

        assertNotVerified(project, step);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, REVISION - 1, REVISION + 1})
    void verifyIdentity_otherRevision_documentChanged(int revision) {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        submitted();

        assertThatThrownBy(() -> tx.verifyIdentity(ID, ADMIN_ID, input(revision)))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DOCUMENT_CHANGED));

        assertNotVerified(project, VERIFYING);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void verifyIdentity_notActive_projectNotActive(ProjectStatus status) {
        Project project = project(status, VERIFYING);

        assertVerifyError(ADMIN_ID, ErrorCode.PROJECT_NOT_ACTIVE);

        assertNotVerified(project, VERIFYING);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
            mode = EnumSource.Mode.EXCLUDE)
    void verifyIdentity_wrongStep_invalidStep(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        submitted();

        assertVerifyError(ADMIN_ID, ErrorCode.INVALID_STEP);

        assertNotVerified(project, step);
    }

    @Test
    void verifyIdentity_unknownProject_notFound() {
        when(projectRepository.findById(ID)).thenReturn(Optional.empty());

        assertVerifyError(ADMIN_ID, ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(projectActivityService);
        Mockito.verify(projectRepository, never()).save(any());
    }

    @Test
    void verifyIdentity_adminAccountMissing_unauthorizedNothingWritten() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        submitted();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.empty());

        assertVerifyError(ADMIN_ID, ErrorCode.UNAUTHORIZED);

        assertNotVerified(project, VERIFYING);
    }

    @Test
    void verifyIdentity_nullAdminId_unauthorized() {
        Project project = project(ProjectStatus.ACTIVE, VERIFYING);
        submitted();

        assertVerifyError(null, ErrorCode.UNAUTHORIZED);

        assertThat(project.getIdentityVerifiedAt()).isNull();
        verifyNoInteractions(userRepository, projectActivityService);
    }

    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final ProjectStep ORIVO = ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN;

    @Test
    void orivoSign_success_signsThenCompletesStepFieldsAndActivity() {
        Project project = signedByCustomer(ORIVO);
        Contract contract = record(KEY, LocalDateTime.now());
        contract.setContractNumber("FP-2026-0001");
        User admin = user();
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));

        tx.orivoSign(ID, ADMIN_ID, PNG);

        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
        assertThat(project.getOrivoSignedBy()).isSameAs(admin);
        assertThat(project.getOrivoSignedAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 17, 30));
        assertThat(contract.getSignPlace()).isNull();
        ArgumentCaptor<String> signedKey = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(entityManager, contractRepository, signedPdfStore, projectRepository,
                projectActivityService);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(contract);
        order.verify(signedPdfStore).signAt(eq(KEY), signedKey.capture(),
                eq(new SignOverlay(PNG, "orivo_sign_place", null)), isNull());
        order.verify(contractRepository).save(contract);
        order.verify(projectRepository).save(project);
        order.verify(projectActivityService).record(project, admin, "Orivo signed the contract");
        assertNewKey(signedKey.getValue());
        assertThat(contract.getFileKey()).isEqualTo(signedKey.getValue());
        // US-46: exactly one owner event "contract signed", no separate stage event
        org.mockito.ArgumentCaptor<NotificationEvent> captor = org.mockito.ArgumentCaptor.forClass(NotificationEvent.class);
        Mockito.verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().types()).containsExactly(NotificationType.CONTRACT_SIGNED);
        assertThat(captor.getValue().params()).isEqualTo(java.util.Map.of("contractNumber", "FP-2026-0001"));
        assertThat(captor.getValue().actorUserId()).isEqualTo(admin.getId());
        assertThat(captor.getValue().dedupKey(NotificationType.CONTRACT_SIGNED))
                .isEqualTo("CONTRACT_SIGNED:" + project.getId());
    }

    @Test
    void orivoSign_legacySignedAndVerified_fromIdentityStep_movesToBuild() {
        Project project = signedByCustomer(VERIFYING);
        record(KEY, LocalDateTime.now());
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));

        tx.orivoSign(ID, ADMIN_ID, PNG);

        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void orivoSign_identityNotVerified_rejectedAndNothingChanged(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);

        assertOrivoError(ADMIN_ID, ErrorCode.IDENTITY_NOT_VERIFIED);

        assertOrivoUnchanged(project, step);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void orivoSign_customerNotSigned_invalidStep(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        project.setIdentityVerifiedAt(LocalDateTime.now());

        assertOrivoError(ADMIN_ID, ErrorCode.INVALID_STEP);

        assertOrivoUnchanged(project, step);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void orivoSign_wrongStep_invalidStep(ProjectStep step) {
        Project project = signedByCustomer(step);

        assertOrivoError(ADMIN_ID, ErrorCode.INVALID_STEP);

        assertOrivoUnchanged(project, step);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void orivoSign_notActive_rejected(ProjectStatus status) {
        Project project = signedByCustomer(ORIVO);
        project.setStatus(status);

        assertOrivoError(ADMIN_ID, ErrorCode.PROJECT_NOT_ACTIVE);

        assertOrivoUnchanged(project, ORIVO);
    }

    @Test
    void orivoSign_unknownProject_notFound() {
        when(projectRepository.findById(ID)).thenReturn(Optional.empty());

        assertOrivoError(ADMIN_ID, ErrorCode.PROJECT_NOT_FOUND);

        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(signedPdfStore, projectActivityService);
    }

    @Test
    void orivoSign_doubleSubmit_secondRejectedWithoutSecondOverlay() {
        Project project = signedByCustomer(ORIVO);
        record(KEY, LocalDateTime.now());
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));

        tx.orivoSign(ID, ADMIN_ID, PNG);
        assertOrivoError(ADMIN_ID, ErrorCode.INVALID_STEP);

        Mockito.verify(signedPdfStore).signAt(any(), any(), any(), any());
        Mockito.verify(projectActivityService).record(any(), any(), any());
    }

    @Test
    void orivoSign_noRecord_contractNotFound() {
        Project project = signedByCustomer(ORIVO);
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.empty());

        assertOrivoError(ADMIN_ID, ErrorCode.CONTRACT_NOT_FOUND);

        assertOrivoUnchanged(project, ORIVO);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void orivoSign_recordWithoutFile_contractNotFound(String key) {
        Project project = signedByCustomer(ORIVO);
        record(key, LocalDateTime.now());

        assertOrivoError(ADMIN_ID, ErrorCode.CONTRACT_NOT_FOUND);

        assertOrivoUnchanged(project, ORIVO);
    }

    @Test
    void orivoSign_adminAccountMissing_unauthorizedAndNothingWritten() {
        Project project = signedByCustomer(ORIVO);
        record(KEY, LocalDateTime.now());
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.empty());

        assertOrivoError(ADMIN_ID, ErrorCode.UNAUTHORIZED);

        assertThat(project.getOrivoSignedBy()).isNull();
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(signedPdfStore, projectActivityService);
    }

    @Test
    void orivoSign_nullAdminId_unauthorized() {
        Project project = signedByCustomer(ORIVO);
        record(KEY, LocalDateTime.now());

        assertOrivoError(null, ErrorCode.UNAUTHORIZED);

        verifyNoInteractions(userRepository, signedPdfStore, projectActivityService);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"SIGN_PLACEHOLDER_NOT_FOUND", "CONTRACT_SIGNING_FAILED"})
    void orivoSign_signingAppError_propagatedAndNothingWritten(ErrorCode code) {
        assertOrivoSigningFailure(new AppException(code), code);
    }

    @Test
    void orivoSign_storageObjectMissing_contractNotFound() {
        assertOrivoSigningFailure(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND), ErrorCode.CONTRACT_NOT_FOUND);
    }

    @Test
    void orivoSign_unexpectedSigningError_signingFailed() {
        assertOrivoSigningFailure(new IllegalStateException("boom"), ErrorCode.CONTRACT_SIGNING_FAILED);
    }

    private void assertOrivoSigningFailure(RuntimeException failure, ErrorCode expected) {
        Project project = signedByCustomer(ORIVO);
        record(KEY, LocalDateTime.now());
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user()));
        doThrow(failure).when(signedPdfStore).signAt(any(), any(), any(), any());

        assertOrivoError(ADMIN_ID, expected);

        assertThat(project.getStep()).isEqualTo(ORIVO);
        assertThat(project.getOrivoSignedAt()).isNull();
        assertThat(project.getOrivoSignedBy()).isNull();
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(projectActivityService);
    }

    private void assertOrivoUnchanged(Project project, ProjectStep step) {
        assertThat(project.getStep()).isEqualTo(step);
        assertThat(project.getOrivoSignedAt()).isNull();
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(signedPdfStore, projectActivityService, eventPublisher);
    }

    private void assertOrivoError(UUID adminId, ErrorCode code) {
        assertThatThrownBy(() -> tx.orivoSign(ID, adminId, PNG))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertVerifyError(UUID adminId, ErrorCode code) {
        assertThatThrownBy(() -> verify(adminId))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertSigningFailure(RuntimeException failure, ErrorCode expected) {
        Project project = verified(AWAITING);
        Contract contract = record(KEY, LocalDateTime.now());
        doThrow(failure).when(signedPdfStore).signAt(any(), any(), any(), any());

        assertError(owner.getId(), expected);

        assertThat(project.getStep()).isEqualTo(AWAITING);
        assertThat(project.getCustomerSignedAt()).isNull();
        assertThat(contract.getSignPlace()).isNull();
        assertThat(contract.getFileKey()).isEqualTo(KEY);
        Mockito.verify(contractRepository, never()).save(any());
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(userRepository, eventPublisher, projectActivityService);
    }

    private void assertUnchanged(Project project, ProjectStep step) {
        assertThat(project.getStep()).isEqualTo(step);
        assertThat(project.getCustomerSignedAt()).isNull();
        verifyNothingWritten();
    }

    private ContractSigningTxImpl newTx(Clock clock) {
        return new ContractSigningTxImpl(projectRepository, contractRepository, userRepository,
                new ProjectStateMachine(), signedPdfStore, eventPublisher, projectActivityService,
                entityManager, clock, signingCodeTx, evidenceRecorder);
    }

    private void verifyNothingWritten() {
        verifyNoInteractions(evidenceRecorder);
        Mockito.verify(contractRepository, never()).save(any());
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(signedPdfStore, userRepository, eventPublisher, projectActivityService);
    }

    private void assertError(UUID actor, ErrorCode code) {
        assertThatThrownBy(() -> tx.customerSign(ID, actor, PNG, PLACE, CODE, CLIENT))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private Project verified(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        project.setIdentityVerifiedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        return project;
    }

    private Project signedByCustomer(ProjectStep step) {
        Project project = verified(step);
        project.setCustomerSignedAt(LocalDateTime.of(2026, 12, 1, 9, 0));
        return project;
    }

    private Contract submitted() {
        Contract contract = record(KEY, LocalDateTime.now());
        contract.setRevision(REVISION);
        return contract;
    }

    private static IdentityVerificationInput input(int revision) {
        return new IdentityVerificationInput(IdentityVerificationMethod.VIDEO_CALL, NOTE, revision);
    }

    private boolean verify(UUID adminId) {
        return tx.verifyIdentity(ID, adminId, input(REVISION));
    }

    private void assertNotVerified(Project project, ProjectStep step) {
        assertThat(project.getStep()).isEqualTo(step);
        assertThat(project.getIdentityVerifiedAt()).isNull();
        assertThat(project.getIdentityVerifiedBy()).isNull();
        assertThat(project.getIdentityVerificationMethod()).isNull();
        assertThat(project.getIdentityVerificationNote()).isNull();
        Mockito.verify(projectRepository, never()).save(any());
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    private static void assertNewKey(String key) {
        assertThat(key).isNotEqualTo(KEY).matches("project/" + ID + "/contract/[0-9a-f-]{36}\\.pdf");
    }

    private Project project(ProjectStatus status, ProjectStep step) {
        Project project = Project.builder().id(ID).name("Shop").customer(owner).status(status).step(step).build();
        when(projectRepository.findById(ID)).thenReturn(Optional.of(project));
        return project;
    }

    private Contract record(String key, LocalDateTime submittedAt) {
        Contract contract = new Contract();
        contract.setFileKey(key);
        contract.setSignerInfoSubmittedAt(submittedAt);
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.of(contract));
        return contract;
    }

    private static User user() {
        User user = User.builder().email(UUID.randomUUID() + "@example.com").build();
        user.setId(UUID.randomUUID());
        return user;
    }

    @Test
    void customerSign_projectCancelledWhileWaitingForTheLock_nothingSigned() {
        Project project = project(ProjectStatus.ACTIVE, AWAITING);
        doAnswer(invocation -> {
            project.setStatus(ProjectStatus.CANCELLED);
            return null;
        }).when(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);

        assertError(owner.getId(), ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(signedPdfStore, eventPublisher, projectActivityService);
    }

    @Test
    void customerSign_success_checksCodeForThisVersionThenRecordsEvidence() {
        Project project = verified(AWAITING);
        User verifier = user();
        project.setIdentityVerifiedBy(verifier);
        project.setIdentityVerificationMethod(IdentityVerificationMethod.VIDEO_CALL);
        Contract contract = record(KEY, LocalDateTime.now());
        contract.setRevision(4);
        SignedPdfStore.SignedPdf hashes = new SignedPdfStore.SignedPdf(SOURCE_SHA, "b".repeat(64));
        when(signedPdfStore.signAt(any(), any(), any(), any())).thenReturn(hashes);

        tx.customerSign(ID, owner.getId(), PNG, PLACE, CODE, CLIENT);

        SigningDocument document = new SigningDocument(ID, null, 4, KEY);
        InOrder order = inOrder(entityManager, signingCodeTx, signedPdfStore, projectRepository, evidenceRecorder);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(signingCodeTx).requireUsable(document, owner.getId(), CODE);
        order.verify(signedPdfStore).signAt(eq(KEY), anyString(), any(), eq(SOURCE_SHA));
        order.verify(projectRepository).save(project);
        order.verify(evidenceRecorder).record(otp, owner, CLIENT, LocalDateTime.of(2026, 12, 31, 17, 30), document,
                contract.getFileKey(), hashes, new SignatureEvidenceRecorder.Verification(
                        IdentityVerificationMethod.VIDEO_CALL, project.getIdentityVerifiedAt(), verifier.getId()));
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"SIGN_CODE_VOID", "SIGN_CODE_EXPIRED"})
    void customerSign_codeNoLongerUsableUnderTheLock_nothingSigned(ErrorCode code) {
        Project project = verified(AWAITING);
        record(KEY, LocalDateTime.now());
        when(signingCodeTx.requireUsable(any(), any(), any())).thenThrow(new AppException(code));

        assertError(owner.getId(), code);
        assertUnchanged(project, AWAITING);
    }

    @Test
    void customerSign_pdfDiffersFromTheCodes_documentChangedAndNothingRecorded() {
        Project project = verified(AWAITING);
        record(KEY, LocalDateTime.now());
        when(signedPdfStore.signAt(any(), any(), any(), eq(SOURCE_SHA)))
                .thenThrow(new AppException(ErrorCode.DOCUMENT_CHANGED));

        assertError(owner.getId(), ErrorCode.DOCUMENT_CHANGED);

        verifyNoInteractions(evidenceRecorder, eventPublisher);
        assertThat(project.getCustomerSignedAt()).isNull();
    }
}

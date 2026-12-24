package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.ContractTemplateDataBuilder;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SignerInfoPrintCheck;
import com.orivo.OS.service.StorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ContractGenerationTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractGenerationTxImplTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String KEY = "project/" + ID + "/contract/contract.pdf";
    private static final byte[] PDF = {1, 2, 3};
    private static final String NUMBER = "FP-2026-0001";
    private static final UUID OWNER_ID = UUID.randomUUID();

    @Mock
    private SigningCodeTx signingCodeTx;
    @Mock
    private SignerInfoPrintCheck signerInfoPrintCheck;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ContractPdfService contractPdfService;
    @Mock
    private ContractTemplateDataBuilder templateDataBuilder;
    @Mock
    private StorageService storageService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private EntityManager entityManager;
    @Mock
    private ProjectActivityService projectActivityService;

    private final User customer = User.builder().email("c@example.com").build();
    private ContractGenerationTxImpl tx;

    @BeforeEach
    void setUp() {
        // 17:30 UTC on 31/12 is already 00:30 on 01/01 in Vietnam
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T17:30:00Z"), ZoneOffset.UTC);
        tx = new ContractGenerationTxImpl(projectRepository, contractRepository, new ProjectStateMachine(),
                contractPdfService, templateDataBuilder, storageService, eventPublisher, entityManager, clock,
                projectActivityService, signingCodeTx, signerInfoPrintCheck);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generateLocked_fromGeneratableStep_locksUploadsUpdatesRecordAndNotifies(ProjectStep step) {
        Project project = project(ProjectStatus.ACTIVE, step);
        Contract contract = record(null);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.generateLocked(ID);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        assertThat(project.getContractFileKey()).isNull();
        assertThat(contract.getContractNumber()).isEqualTo(NUMBER);
        assertNewKey(contract.getFileKey());
        assertThat(contract.getRevision()).isEqualTo(1);
        assertThat(contract.getSignDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(contract.getGeneratedAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 17, 30));
        InOrder order = inOrder(projectRepository, entityManager, contractRepository, contractPdfService,
                storageService, eventPublisher);
        order.verify(projectRepository).findById(ID);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(contractRepository).findByProjectId(ID);
        order.verify(entityManager).refresh(contract);
        order.verify(contractPdfService).render(any(), any(), any());
        order.verify(storageService).putBytes(contract.getFileKey(), PDF, "application/pdf");
        order.verify(contractRepository).save(contract);
        order.verify(projectRepository).save(project);
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        order.verify(eventPublisher).publishEvent(captor.capture());
        NotificationEvent event = captor.getValue();
        assertThat(event.types()).containsExactly(NotificationType.CONTRACT_READY);
        assertThat(event.projectId()).isEqualTo(ID);
        assertThat(event.invoiceId()).isNull();
        assertThat(event.actorUserId()).isNull();
        assertThat(event.params()).isEqualTo(Map.of("contractNumber", NUMBER));
        assertThat(event.dedupKey(NotificationType.CONTRACT_READY)).isEqualTo("CONTRACT_READY:" + ID);
        verifyNoMoreInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"2026-12-31T16:59:59Z, 2026-12-31", "2026-12-31T17:00:00Z, 2027-01-01"})
    void generateLocked_signDateFollowsVietnamTimeAtYearBoundary(String instant, LocalDate expected) {
        Clock boundary = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
        tx = new ContractGenerationTxImpl(projectRepository, contractRepository, new ProjectStateMachine(),
                contractPdfService, templateDataBuilder, storageService, eventPublisher, entityManager,
                boundary, projectActivityService, signingCodeTx, signerInfoPrintCheck);
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_PRICE_CONFIRMED);
        Contract contract = record(null);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.generateLocked(ID);

        assertThat(contract.getSignDate()).isEqualTo(expected);
        verify(templateDataBuilder).build(any(), eq(contract), isNull(), eq(expected));
    }

    @Test
    void generateLocked_calledTwice_secondIsRejectedAndNotifiesOnlyOnce() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        Contract contract = record(null);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.generateLocked(ID);
        assertError(ErrorCode.INVALID_STEP);

        assertThat(contract.getContractNumber()).isEqualTo(NUMBER);
        verify(contractPdfService).render(any(), any(), any());
        verify(storageService).putBytes(contract.getFileKey(), PDF, "application/pdf");
        assertThat(contract.getRevision()).isEqualTo(1);
        verify(eventPublisher).publishEvent(any(NotificationEvent.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void generateLocked_legacyAwaitingSignWithoutFile_keepsStepAndDoesNotNotify(String fileKey) {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        project.setContractFileKey("contracts/old/contract.pdf");
        Contract contract = record(fileKey);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.generateLocked(ID);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        assertThat(project.getContractFileKey()).isEqualTo("contracts/old/contract.pdf");
        assertNewKey(contract.getFileKey());
        assertThat(contract.getSignDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        verify(contractRepository).save(contract);
        verify(projectRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void generateLocked_awaitingSignWithFile_isRejected() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        record(KEY);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractPdfService, storageService, eventPublisher);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = {"CONFIRM_PRICE_CONFIRMED",
            "CONFIRM_CONTRACT_GENERATING", "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN"})
    void generateLocked_otherStep_isRejected(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);
        record(null);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractPdfService, storageService, eventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void generateLocked_inactiveProject_isRejected(ProjectStatus status) {
        project(status, ProjectStep.CONFIRM_CONTRACT_GENERATING);

        assertError(ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(contractRepository, contractPdfService, storageService, eventPublisher);
    }

    @Test
    void generateLocked_unknownProject_throwsNotFound() {
        assertError(ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(entityManager, contractRepository, contractPdfService, storageService,
                eventPublisher);
    }

    @Test
    void generateLocked_noRecord_failsGeneration() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);

        assertError(ErrorCode.CONTRACT_GENERATION_FAILED);

        verifyNoInteractions(contractPdfService, storageService, eventPublisher);
    }

    @Test
    void generateLocked_renderFails_propagatesWithoutSideEffects() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        Contract contract = record(null);
        when(contractPdfService.render(any(), any(), any())).thenThrow(new AppException(ErrorCode.CONTRACT_TEMPLATE_MISSING));

        assertError(ErrorCode.CONTRACT_TEMPLATE_MISSING);

        assertUnchanged(project, contract);
        verifyNoInteractions(storageService, eventPublisher);
    }

    @Test
    void generateLocked_uploadFails_wrapsAsGenerationFailed_thenRetryReusesNumber() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        Contract contract = record(null);
        RuntimeException cause = new RuntimeException("R2 down");
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);
        when(storageService.putBytes(anyString(), eq(PDF), eq("application/pdf"))).thenThrow(cause).thenReturn(KEY);

        assertThatThrownBy(() -> tx.generateLocked(ID))
                .isInstanceOf(AppException.class)
                .hasCause(cause)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONTRACT_GENERATION_FAILED);

        assertUnchanged(project, contract);
        verifyNoInteractions(eventPublisher);

        tx.generateLocked(ID);

        assertThat(contract.getContractNumber()).isEqualTo(NUMBER);
        assertNewKey(contract.getFileKey());
        verify(eventPublisher).publishEvent(any(NotificationEvent.class));
    }

    @Test
    void generateLocked_runsInItsOwnTransaction() throws Exception {
        Transactional transactional = ContractGenerationTxImpl.class
                .getMethod("generateLocked", UUID.class).getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    @Test
    void regenerate_owner_writesNewKeyStoresSnapshotAndAsksAdminsToVerify() {
        Project project = signable();
        Contract contract = record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);
        SignerInfo input = signer();

        tx.regenerate(ID, OWNER_ID, input);

        verify(signingCodeTx).voidOpen(ID, SigningOtpVoidReason.DOCUMENT_CHANGED);

        LocalDateTime now = LocalDateTime.of(2026, 12, 31, 17, 30);
        // business date is the Vietnam one, not the date of the stored UTC time
        LocalDate vnDate = LocalDate.of(2027, 1, 1);
        SignerInfo expected = signer();
        expected.setUpdatedAt(now);
        assertThat(contract.getSignerInfo()).isEqualTo(expected);
        assertThat(customer.getSignerInfo()).isEqualTo(expected).isNotSameAs(contract.getSignerInfo());
        assertThat(contract.getSignerInfoSubmittedAt()).isEqualTo(now);
        assertThat(contract.getGeneratedAt()).isEqualTo(now);
        assertThat(contract.getSignDate()).isEqualTo(vnDate);
        assertThat(contract.getContractNumber()).isEqualTo(NUMBER);
        assertNewKey(contract.getFileKey());
        assertThat(contract.getRevision()).isEqualTo(1);
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        assertThat(customer.getEmail()).isEqualTo("c@example.com");
        verify(templateDataBuilder).build(project, contract, contract.getSignerInfo(), vnDate);
        InOrder order = inOrder(entityManager, contractPdfService, storageService, contractRepository,
                projectActivityService);
        order.verify(entityManager).refresh(project, LockModeType.PESSIMISTIC_WRITE);
        order.verify(contractPdfService).render(any(), any(), any());
        order.verify(storageService).putBytes(contract.getFileKey(), PDF, "application/pdf");
        order.verify(contractRepository).save(contract);
        order.verify(entityManager).merge(customer);
        // exact action text: no submitted value (ID number) may appear in the activity
        order.verify(projectActivityService).record(project, customer, "Signer information submitted");
        verify(projectRepository).save(project);
        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        NotificationEvent event = captor.getValue();
        assertThat(event.types()).containsExactly(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED);
        assertThat(event.actorUserId()).isEqualTo(OWNER_ID);
        assertThat(event.params()).isEqualTo(Map.of("contractNumber", NUMBER));
        assertThat(event.dedupKey(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED))
                .isEqualTo("ADMIN_IDENTITY_VERIFICATION_REQUIRED:" + ID + ":1");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void regenerate_clearsAnEarlierVerificationAndRaisesTheRevision(ProjectStep step) {
        customer.setId(OWNER_ID);
        Project project = project(ProjectStatus.ACTIVE, step);
        project.setIdentityVerifiedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        project.setIdentityVerifiedBy(User.builder().email("admin@example.com").build());
        project.setIdentityVerificationMethod(IdentityVerificationMethod.VIDEO_CALL);
        project.setIdentityVerificationNote("note");
        Contract contract = record(KEY);
        contract.setRevision(4);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.regenerate(ID, OWNER_ID, signer());

        assertThat(project.getIdentityVerifiedAt()).isNull();
        assertThat(project.getIdentityVerifiedBy()).isNull();
        assertThat(project.getIdentityVerificationMethod()).isNull();
        assertThat(project.getIdentityVerificationNote()).isNull();
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        assertThat(contract.getRevision()).isEqualTo(5);
        assertNewKey(contract.getFileKey());
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void regenerate_customerAlreadySigned_isRejected(ProjectStep step) {
        customer.setId(OWNER_ID);
        project(ProjectStatus.ACTIVE, step).setCustomerSignedAt(LocalDateTime.of(2026, 12, 1, 8, 0));

        assertRegenerateError(OWNER_ID, ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRepository, contractPdfService, storageService, eventPublisher);
    }

    @Test
    void regenerate_laterProfileChange_doesNotAlterContractSnapshot() {
        signable();
        Contract contract = record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.regenerate(ID, OWNER_ID, signer());
        customer.getSignerInfo().setName("Changed");
        customer.getSignerInfo().setIdNumber("999999999999");

        assertThat(contract.getSignerInfo().getName()).isEqualTo("Nguyen Van A");
        assertThat(contract.getSignerInfo().getIdNumber()).isEqualTo("012345678901");
    }

    @Test
    void regenerate_nonOwner_isForbidden() {
        signable();

        assertRegenerateError(UUID.randomUUID(), ErrorCode.FORBIDDEN_ACCESS);
        assertRegenerateError(null, ErrorCode.FORBIDDEN_ACCESS);

        verifyNoInteractions(contractRepository, contractPdfService, storageService, projectActivityService);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void regenerate_inactiveProject_isRejected(ProjectStatus status) {
        customer.setId(OWNER_ID);
        project(status, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);

        assertRegenerateError(OWNER_ID, ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(contractRepository, contractPdfService, storageService, projectActivityService);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void regenerate_wrongStep_isRejected(ProjectStep step) {
        customer.setId(OWNER_ID);
        project(ProjectStatus.ACTIVE, step);

        assertRegenerateError(OWNER_ID, ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRepository, contractPdfService, storageService, projectActivityService);
    }

    @Test
    void regenerate_noRecord_throwsContractNotFound() {
        signable();

        assertRegenerateError(OWNER_ID, ErrorCode.CONTRACT_NOT_FOUND);

        verifyNoInteractions(contractPdfService, storageService, projectActivityService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void regenerate_recordWithoutFile_throwsContractNotFound(String fileKey) {
        signable();
        record(fileKey);

        assertRegenerateError(OWNER_ID, ErrorCode.CONTRACT_NOT_FOUND);

        verifyNoInteractions(contractPdfService, storageService, projectActivityService);
    }

    @Test
    void regenerate_renderFails_keepsOldPdfAndProfile() {
        signable();
        Contract contract = record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenThrow(new IllegalStateException("jasper"));

        assertRegenerateError(OWNER_ID, ErrorCode.CONTRACT_GENERATION_FAILED);

        assertNothingStored(contract);
        verifyNoInteractions(storageService);
    }

    @Test
    void regenerate_templateMissing_keepsItsErrorCode() {
        signable();
        Contract contract = record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenThrow(new AppException(ErrorCode.CONTRACT_TEMPLATE_MISSING));

        assertRegenerateError(OWNER_ID, ErrorCode.CONTRACT_TEMPLATE_MISSING);

        assertNothingStored(contract);
        verifyNoInteractions(storageService);
    }

    @Test
    void regenerate_uploadFails_keepsRecordAndProfile() {
        signable();
        Contract contract = record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);
        when(storageService.putBytes(anyString(), eq(PDF), eq("application/pdf")))
                .thenThrow(new RuntimeException("R2 down"));

        assertRegenerateError(OWNER_ID, ErrorCode.CONTRACT_GENERATION_FAILED);

        assertNothingStored(contract);
        assertThat(contract.getFileKey()).isEqualTo(KEY);
        assertThat(contract.getRevision()).isZero();
    }

    @Test
    void regenerate_runsInItsOwnTransaction() throws Exception {
        Transactional transactional = ContractGenerationTxImpl.class
                .getMethod("regenerate", UUID.class, UUID.class, SignerInfo.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    @ParameterizedTest
    @EnumSource(CustomerCountry.class)
    void generateLocked_rendersWithContractTypeAndProjectCountry(CustomerCountry country) {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING).setCountry(country);
        record(null).setContractType(ProjectContractType.FIXED_PRICE);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.generateLocked(ID);

        verify(contractPdfService).render(any(), eq(ProjectContractType.FIXED_PRICE), eq(country));
        verifyNoInteractions(signerInfoPrintCheck);
    }

    @Test
    void regenerate_globalProject_checksThatSignerValuesCanBePrintedAndRendersEnglish() {
        signable().setCountry(CustomerCountry.GLOBAL);
        record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);
        SignerInfo input = signer();

        tx.regenerate(ID, OWNER_ID, input);

        InOrder order = inOrder(signerInfoPrintCheck, contractPdfService);
        order.verify(signerInfoPrintCheck).requirePrintable(input);
        order.verify(contractPdfService).render(any(), any(), eq(CustomerCountry.GLOBAL));
    }

    @Test
    void regenerate_globalProjectWithUnprintableSigner_changesNothing() {
        signable().setCountry(CustomerCountry.GLOBAL);
        Contract contract = record(KEY);
        doThrow(new FieldValidationException(ErrorCode.INVALID_SIGNER_INFO, Map.of("name", "x")))
                .when(signerInfoPrintCheck).requirePrintable(any());

        assertRegenerateError(OWNER_ID, ErrorCode.INVALID_SIGNER_INFO);

        assertNothingStored(contract);
        verifyNoInteractions(contractPdfService, storageService, signingCodeTx);
    }

    @Test
    void regenerate_vietnamProject_doesNotCheckPrintability() {
        signable();
        record(KEY);
        when(contractPdfService.render(any(), any(), any())).thenReturn(PDF);

        tx.regenerate(ID, OWNER_ID, signer());

        verifyNoInteractions(signerInfoPrintCheck);
        verify(contractPdfService).render(any(), any(), eq(CustomerCountry.VIETNAM));
    }

    private static void assertNewKey(String key) {
        assertThat(key).isNotEqualTo(KEY).matches("project/" + ID + "/contract/[0-9a-f-]{36}\\.pdf");
    }

    private Project signable() {
        customer.setId(OWNER_ID);
        return project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
    }

    private static SignerInfo signer() {
        return SignerInfo.builder().name("Nguyen Van A").idType(SignerIdType.CCCD).idNumber("012345678901")
                .phone("0901234567").email("a@example.com").address("Ha Noi").build();
    }

    private void assertRegenerateError(UUID actor, ErrorCode code) {
        assertThatThrownBy(() -> tx.regenerate(ID, actor, signer()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }

    private void assertNothingStored(Contract contract) {
        assertThat(contract.getSignerInfo()).isNull();
        assertThat(contract.getSignerInfoSubmittedAt()).isNull();
        assertThat(contract.getSignDate()).isNull();
        assertThat(contract.getGeneratedAt()).isNull();
        assertThat(customer.getSignerInfo()).isNull();
        verify(contractRepository, never()).save(any());
        verify(entityManager, never()).merge(any());
        verifyNoInteractions(projectActivityService, eventPublisher);
    }

    private void assertUnchanged(Project project, Contract contract) {
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(contract.getFileKey()).isNull();
        assertThat(contract.getSignDate()).isNull();
        assertThat(contract.getGeneratedAt()).isNull();
        verify(contractRepository, never()).save(any());
        verify(projectRepository, never()).save(any());
    }

    private Project project(ProjectStatus status, ProjectStep step) {
        Project project = Project.builder().id(ID).name("Shop").customer(customer)
                .status(status).step(step).build();
        when(projectRepository.findById(ID)).thenReturn(Optional.of(project));
        return project;
    }

    private Contract record(String fileKey) {
        Contract contract = Contract.builder().projectId(ID).contractNumber(NUMBER).fileKey(fileKey).build();
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.of(contract));
        return contract;
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> tx.generateLocked(ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}

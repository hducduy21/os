package com.orivo.OS.service;

import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.SignCodeInvalidException;
import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.impl.ContractServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests of the {@link ContractServiceImpl} facade: precheck and call order.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractServiceImplTest {

    private static final UUID ID = UUID.randomUUID();

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ContractRecordService contractRecordService;
    @Mock
    private ContractGenerationTx contractGenerationTx;
    @Mock
    private StorageService storageService;
    @Mock
    private CustomerSignValidator customerSignValidator;
    @Mock
    private ContractSigningTx contractSigningTx;
    @Mock
    private SignCodeService signCodeService;
    @InjectMocks
    private ContractServiceImpl contractService;

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generate_generatableStep_prechecksThenEnsuresRecordThenGeneratesLocked(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);
        when(contractRecordService.ensureFor(ID)).thenReturn(Contract.builder().contractNumber("FP-2026-0001").build());

        contractService.generate(ID);

        InOrder order = inOrder(projectRepository, contractRepository, contractRecordService, contractGenerationTx);
        order.verify(projectRepository).findById(ID);
        order.verify(contractRepository).findByProjectId(ID);
        order.verify(contractRecordService).ensureFor(ID);
        order.verify(contractGenerationTx).generateLocked(ID);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"NULL, false", "NULL, true", "'', true", "'  ', true"})
    void generate_legacyAwaitingSignWithoutFile_isAllowed(String fileKey, boolean hasRecord) {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        Contract contract = Contract.builder().contractNumber("FP-2026-0001").fileKey(fileKey).build();
        when(contractRepository.findByProjectId(ID))
                .thenReturn(hasRecord ? Optional.of(contract) : Optional.empty());
        when(contractRecordService.ensureFor(ID)).thenReturn(contract);

        contractService.generate(ID);

        verify(contractGenerationTx).generateLocked(ID);
    }

    @Test
    void generate_awaitingSignWithFile_isRejected() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        when(contractRepository.findByProjectId(ID))
                .thenReturn(Optional.of(Contract.builder().fileKey(StorageKeys.projectContract(ID)).build()));

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRecordService, contractGenerationTx);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = {"CONFIRM_PRICE_CONFIRMED",
            "CONFIRM_CONTRACT_GENERATING", "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN"})
    void generate_otherStep_isRejectedBeforeAnyRecord(ProjectStep step) {
        project(ProjectStatus.ACTIVE, step);

        assertError(ErrorCode.INVALID_STEP);

        verifyNoInteractions(contractRecordService, contractGenerationTx);
    }

    @Test
    void generate_unknownProject_throwsNotFound() {
        assertError(ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(contractRepository, contractRecordService, contractGenerationTx);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, mode = EnumSource.Mode.EXCLUDE, names = {"ACTIVE", "PAUSED"})
    void generate_inactiveProject_isRejected(ProjectStatus status) {
        project(status, ProjectStep.CONFIRM_CONTRACT_GENERATING);

        assertError(ErrorCode.PROJECT_NOT_ACTIVE);

        verifyNoInteractions(contractRepository, contractRecordService, contractGenerationTx);
    }

    @Test
    void generate_recordCreationFails_doesNotGenerate() {
        project(ProjectStatus.ACTIVE, ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(contractRecordService.ensureFor(ID)).thenThrow(new AppException(ErrorCode.INVALID_CONTRACT_TYPE));

        assertError(ErrorCode.INVALID_CONTRACT_TYPE);

        verifyNoInteractions(contractGenerationTx);
    }

    @Test
    void facade_hasNoTransactionOfItsOwn() throws Exception {
        assertThat(ContractServiceImpl.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(ContractServiceImpl.class.getMethod("generate", UUID.class)
                .isAnnotationPresent(Transactional.class)).isFalse();
    }

    @Test
    void getContractPdf_returnsStoredBytesNamedByContractNumber() {
        record("key");
        byte[] pdf = {1, 2};
        when(storageService.getObject("key"))
                .thenReturn(new StorageService.StoredObject(pdf, "application/pdf"));

        ContractService.ContractFile file = contractService.getContractPdf(ID);

        assertThat(file.content()).isEqualTo(pdf);
        assertThat(file.fileName()).isEqualTo("FP-2026-0001.pdf");
    }

    @Test
    void getContractPdf_noRecord_throwsContractNotFound() {
        assertViewError(ErrorCode.CONTRACT_NOT_FOUND);

        verifyNoInteractions(storageService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void getContractPdf_recordWithoutFile_throwsContractNotFound(String fileKey) {
        record(fileKey);

        assertViewError(ErrorCode.CONTRACT_NOT_FOUND);

        verifyNoInteractions(storageService);
    }

    @Test
    void getContractPdf_missingObject_throwsContractNotFound() {
        record("key");
        when(storageService.getObject("key")).thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND));

        assertViewError(ErrorCode.CONTRACT_NOT_FOUND);
    }

    @Test
    void getContractPdf_otherStorageError_isNotHidden() {
        record("key");
        when(storageService.getObject("key")).thenThrow(new AppException(ErrorCode.CONTRACT_GENERATION_FAILED));

        assertViewError(ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void regenerate_delegatesToLockedTransaction() {
        UUID actor = UUID.randomUUID();
        SignerInfo info = SignerInfo.builder().name("A").build();

        contractService.regenerate(ID, actor, info);

        verify(contractGenerationTx).regenerate(ID, actor, info);
        verifyNoInteractions(projectRepository, contractRepository, contractRecordService, storageService);
    }

    private void record(String fileKey) {
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.of(
                Contract.builder().contractNumber("FP-2026-0001").fileKey(fileKey).build()));
    }

    private void assertViewError(ErrorCode code) {
        assertThatThrownBy(() -> contractService.getContractPdf(ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }

    private void project(ProjectStatus status, ProjectStep step) {
        when(projectRepository.findById(ID))
                .thenReturn(Optional.of(Project.builder().id(ID).status(status).step(step).build()));
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> contractService.generate(ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }

    private static final ClientInfo CLIENT = ClientInfo.of("203.0.113.9", "JUnit");

    private CustomerSignRequest validRequest(String code) {
        CustomerSignRequest request = new CustomerSignRequest();
        request.setOtpCode(code);
        when(customerSignValidator.validate(request))
                .thenReturn(new CustomerSignValidator.ValidatedSign(new byte[]{1}, "Hue"));
        return request;
    }

    @Test
    void customerSign_validatesThenChecksCodeThenRunsTransaction() {
        UUID projectId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        contractService.customerSign(projectId, actorId, validRequest(" 012345 "), CLIENT);

        InOrder order = inOrder(customerSignValidator, signCodeService, contractSigningTx);
        order.verify(customerSignValidator).validate(any());
        order.verify(signCodeService).verifyForContract(projectId, actorId, "012345");
        order.verify(contractSigningTx).customerSign(projectId, actorId, new byte[]{1}, "Hue", "012345", CLIENT);
    }

    @Test
    void customerSign_invalidRequest_nothingLoadedOrSigned() {
        CustomerSignRequest request = new CustomerSignRequest();
        when(customerSignValidator.validate(request))
                .thenThrow(new AppException(ErrorCode.INVALID_SIGNATURE));

        assertThatThrownBy(() -> contractService.customerSign(UUID.randomUUID(), UUID.randomUUID(), request, CLIENT))
                .isInstanceOf(AppException.class);

        verifyNoInteractions(signCodeService, contractSigningTx, projectRepository, contractRepository, storageService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "12345", "1234567", "12345a", "12 456"})
    void customerSign_malformedCode_fieldErrorWithoutUsingATry(String code) {
        CustomerSignRequest request = validRequest(code);

        assertThatThrownBy(() -> contractService.customerSign(UUID.randomUUID(), UUID.randomUUID(), request, CLIENT))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getFieldErrors()).containsKey("otpCode"));

        verifyNoInteractions(signCodeService, contractSigningTx);
    }

    @Test
    void customerSign_wrongCode_signingNeverStarts() {
        CustomerSignRequest request = validRequest("123456");
        doThrow(new SignCodeInvalidException(3)).when(signCodeService).verifyForContract(any(), any(), any());

        assertThatThrownBy(() -> contractService.customerSign(UUID.randomUUID(), UUID.randomUUID(), request, CLIENT))
                .isInstanceOf(SignCodeInvalidException.class);

        verifyNoInteractions(contractSigningTx);
    }

    @Test
    void customerSign_documentChangedWhileSigning_voidsCodeAndReportsVoid() {
        UUID projectId = UUID.randomUUID();
        CustomerSignRequest request = validRequest("123456");
        AppException changed = new AppException(ErrorCode.DOCUMENT_CHANGED);
        doThrow(changed).when(contractSigningTx).customerSign(any(), any(), any(), any(), any(), any());
        AppException voided = new AppException(ErrorCode.SIGN_CODE_VOID);
        when(signCodeService.documentChanged(projectId, changed)).thenReturn(voided);

        assertThatThrownBy(() -> contractService.customerSign(projectId, UUID.randomUUID(), request, CLIENT))
                .isSameAs(voided);
    }

    @Test
    void customerSign_otherSigningError_codeKeptForRetry() {
        CustomerSignRequest request = validRequest("123456");
        AppException failed = new AppException(ErrorCode.CONTRACT_SIGNING_FAILED);
        doThrow(failed).when(contractSigningTx).customerSign(any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> contractService.customerSign(UUID.randomUUID(), UUID.randomUUID(), request, CLIENT))
                .isSameAs(failed);

        verify(signCodeService, never()).documentChanged(any(), any());
    }

    @Test
    void orivoSign_validImage_delegatesDecodedPngToLockedTx() throws Exception {
        byte[] png = SignatureImageTestPng.drawn();
        UUID adminId = UUID.randomUUID();

        contractService.orivoSign(ID, adminId, OrivoSignRequest.builder()
                .signatureImage(java.util.Base64.getEncoder().encodeToString(png)).build());

        verify(contractSigningTx).orivoSign(ID, adminId, png);
        verifyNoInteractions(projectRepository, contractRepository);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "not-a-png-at-all!"})
    void orivoSign_invalidImage_400BeforeAnyLoad(String image) {
        OrivoSignRequest request = OrivoSignRequest.builder().signatureImage(image).build();

        assertThatThrownBy(() -> contractService.orivoSign(ID, UUID.randomUUID(), request))
                .isInstanceOfSatisfying(com.orivo.OS.exception.FieldValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE));

        verifyNoInteractions(contractSigningTx, projectRepository, contractRepository);
    }

    @Test
    void orivoSign_nullRequest_invalidSignature() {
        assertThatThrownBy(() -> contractService.orivoSign(ID, UUID.randomUUID(), null))
                .isInstanceOfSatisfying(com.orivo.OS.exception.FieldValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE));

        verifyNoInteractions(contractSigningTx);
    }

    @Test
    void orivoSign_txError_propagates() {
        byte[] png = SignatureImageTestPng.drawn();
        UUID adminId = UUID.randomUUID();
        doThrow(new AppException(ErrorCode.IDENTITY_NOT_VERIFIED))
                .when(contractSigningTx).orivoSign(ID, adminId, png);

        assertThatThrownBy(() -> contractService.orivoSign(ID, adminId, OrivoSignRequest.builder()
                .signatureImage(java.util.Base64.getEncoder().encodeToString(png)).build()))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IDENTITY_NOT_VERIFIED));
    }

    private static IdentityVerificationRequest verification() {
        return IdentityVerificationRequest.builder().method("PHONE_CALL").note("  called  ").documentRevision(2).build();
    }

    private static final IdentityVerificationInput VERIFICATION =
            new IdentityVerificationInput(IdentityVerificationMethod.PHONE_CALL, "called", 2);

    @Test
    void verifyIdentity_delegatesTheNormalizedInputToTxOnlyWithoutLoadingAnything() {
        UUID adminId = UUID.randomUUID();
        when(contractSigningTx.verifyIdentity(ID, adminId, VERIFICATION)).thenReturn(true);

        contractService.verifyIdentity(ID, adminId, verification());

        verify(contractSigningTx).verifyIdentity(ID, adminId, VERIFICATION);
        verifyNoMoreInteractions(contractSigningTx);
        verifyNoInteractions(projectRepository, contractRepository);
    }

    @Test
    void verifyIdentity_alreadyVerified_stillSucceeds() {
        UUID adminId = UUID.randomUUID();
        when(contractSigningTx.verifyIdentity(ID, adminId, VERIFICATION)).thenReturn(false);

        contractService.verifyIdentity(ID, adminId, verification());

        verify(contractSigningTx).verifyIdentity(ID, adminId, VERIFICATION);
    }

    @Test
    void verifyIdentity_invalidRequest_fieldErrorsAndTxNotCalled() {
        assertThatThrownBy(() -> contractService.verifyIdentity(ID, UUID.randomUUID(), null))
                .isInstanceOfSatisfying(com.orivo.OS.exception.FieldValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));

        verifyNoInteractions(contractSigningTx, projectRepository, contractRepository);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"PROJECT_NOT_FOUND", "PROJECT_NOT_ACTIVE", "PROJECT_PAUSED",
            "SIGNER_INFO_REQUIRED", "DOCUMENT_CHANGED", "INVALID_STEP", "UNAUTHORIZED"})
    void verifyIdentity_txError_propagates(ErrorCode code) {
        UUID adminId = UUID.randomUUID();
        when(contractSigningTx.verifyIdentity(ID, adminId, VERIFICATION)).thenThrow(new AppException(code));

        assertThatThrownBy(() -> contractService.verifyIdentity(ID, adminId, verification()))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}

package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.service.SigningCodeTx;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.dto.report.AppendixTemplateData;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppendixPdfService;
import com.orivo.OS.service.AppendixTemplateDataBuilder;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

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
 * Unit tests of {@link ChangeRequestAppendixTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestAppendixTxImplTest {

    private static final byte[] PDF = {1, 2};

    @Mock
    private ChangeRequestGuard guard;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AppendixTemplateDataBuilder builder;
    @Mock
    private AppendixPdfService pdfService;
    @Mock
    private StorageService storageService;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private SigningCodeTx signingCodeTx;

    private final User owner = ChangeRequestActionFixture.user();
    private ChangeRequestAppendixTxImpl tx;

    @BeforeEach
    void setUp() {
        tx = new ChangeRequestAppendixTxImpl(guard, changeRequestRepository, contractRepository, userRepository,
                new ProjectStateMachine(), builder, pdfService, storageService, activityService, eventPublisher,
                ChangeRequestActionFixture.CLOCK, signingCodeTx);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING"})
    void generate_uploadsUpdatesStepRecordsActivityAndPublishes(ProjectStep step) {
        ChangeRequest cr = locked(step);
        SignerInfo signer = SignerInfo.builder().name("An").build();
        User admin = ChangeRequestActionFixture.user();
        when(contractRepository.findByProjectId(cr.getProject().getId()))
                .thenReturn(Optional.of(Contract.builder().signerInfo(signer).contractNumber("FP-2026-0001").build()));
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(pdfService.render(any(), any())).thenReturn(PDF);

        tx.generateLocked(cr.getId(), admin.getId());

        verify(builder).build(eq(cr), eq(cr.getProject()), eq(signer), any(), eq("FP-2026-0001"));
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).putBytes(key.capture(), eq(PDF), eq("application/pdf"));
        assertThat(key.getValue()).matches("project/" + cr.getProject().getId() + "/change-requests/" + cr.getId()
                + "/appendix/[0-9a-f-]{36}\\.pdf");
        assertThat(cr.getAppendixFileKey()).isEqualTo(key.getValue());
        assertThat(cr.getAppendixRevision()).isEqualTo(1);
        assertThat(cr.getAppendixGeneratedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        verify(changeRequestRepository).save(cr);
        verify(signingCodeTx).voidOpen(cr.getId(), SigningOtpVoidReason.DOCUMENT_CHANGED);
        verify(activityService).record(cr.getProject(), admin, "CR-01 appendix generated");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher, times(2)).publishEvent(event.capture());
        assertThat(event.getAllValues()).flatExtracting(NotificationEvent::types)
                .containsExactly(NotificationType.CR_APPENDIX_READY, NotificationType.ADMIN_CR_VERIFICATION_REQUIRED);
    }

    @ParameterizedTest
    @EnumSource(CustomerCountry.class)
    void generate_rendersInTheProjectCountry(CustomerCountry country) {
        ChangeRequest cr = locked(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        cr.getProject().setCountry(country);
        when(pdfService.render(any(), any())).thenReturn(PDF);

        tx.generateLocked(cr.getId(), null);

        verify(pdfService).render(any(), eq(country));
    }

    @Test
    void generate_noContractAndUnknownActor_usesNullSignerAndOwner() {
        ChangeRequest cr = locked(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(contractRepository.findByProjectId(cr.getProject().getId())).thenReturn(Optional.empty());
        when(pdfService.render(any(), any())).thenReturn(PDF);

        tx.generateLocked(cr.getId(), null);

        verify(builder).build(eq(cr), eq(cr.getProject()), isNull(), any(), isNull());
        verify(activityService).record(cr.getProject(), owner, "CR-01 appendix generated");
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN",
            "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void generate_verifiedUnsignedRevisionZero_clearsVerificationAndRaisesRevision(ProjectStep step) {
        ChangeRequest cr = locked(step);
        cr.setAppendixFileKey("old.pdf");
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW.minusDays(1));
        cr.setIdentityVerifiedBy(ChangeRequestActionFixture.user());
        cr.setIdentityVerificationMethod(IdentityVerificationMethod.VIDEO_CALL);
        cr.setIdentityVerificationNote("old note");
        when(pdfService.render(any(), any())).thenReturn(PDF);

        tx.generateLocked(cr.getId(), null);

        assertThat(cr.getIdentityVerifiedAt()).isNull();
        assertThat(cr.getIdentityVerifiedBy()).isNull();
        assertThat(cr.getIdentityVerificationMethod()).isNull();
        assertThat(cr.getIdentityVerificationNote()).isNull();
        assertThat(cr.getAppendixRevision()).isEqualTo(1);
        assertThat(cr.getAppendixFileKey()).isNotEqualTo("old.pdf");
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        verify(changeRequestRepository).save(cr);
        // the owner was already asked to sign the old document: one "process changed" instead of "appendix ready"
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher, times(2)).publishEvent(event.capture());
        assertThat(event.getAllValues()).flatExtracting(NotificationEvent::types).containsExactly(
                NotificationType.SIGNING_PROCESS_CHANGED, NotificationType.ADMIN_CR_VERIFICATION_REQUIRED);
        assertThat(event.getAllValues().getFirst().inAppOnly()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = {"CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN",
            "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void generate_appendixWithRevision_rejectedAndKeepsVerification(ProjectStep step) {
        ChangeRequest cr = locked(step);
        cr.setAppendixRevision(1);
        cr.setIdentityVerifiedAt(ChangeRequestActionFixture.NOW);

        assertError(() -> tx.generateLocked(cr.getId(), null), ErrorCode.INVALID_STEP);

        assertThat(cr.getIdentityVerifiedAt()).isEqualTo(ChangeRequestActionFixture.NOW);
        verifyNoInteractions(pdfService, storageService, eventPublisher, activityService, changeRequestRepository);
    }

    @Test
    void generate_signedByCustomer_rejected() {
        ChangeRequest cr = locked(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        cr.setCustomerSignedAt(ChangeRequestActionFixture.NOW);

        assertError(() -> tx.generateLocked(cr.getId(), null), ErrorCode.INVALID_STEP);

        verifyNoInteractions(pdfService, storageService, eventPublisher, activityService, changeRequestRepository);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class,
            names = {"CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER"})
    void generate_wrongStep_rejectsWithoutSideEffects(ProjectStep step) {
        ChangeRequest cr = locked(step);

        assertError(() -> tx.generateLocked(cr.getId(), null), ErrorCode.INVALID_STEP);

        verifyNoInteractions(pdfService, storageService, eventPublisher, activityService);
    }

    @Test
    void generate_withdrawnCr_isNotGenerated() {
        UUID id = UUID.randomUUID();
        when(guard.lockForAdmin(id)).thenThrow(new AppException(ErrorCode.CHANGE_REQUEST_CLOSED));

        assertError(() -> tx.generateLocked(id, null), ErrorCode.CHANGE_REQUEST_CLOSED);

        verifyNoInteractions(pdfService, storageService, eventPublisher);
    }

    @Test
    void generate_renderFailure_writesNothing() {
        ChangeRequest cr = locked(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(pdfService.render(any(), any())).thenThrow(new AppException(ErrorCode.APPENDIX_TEMPLATE_MISSING));

        assertError(() -> tx.generateLocked(cr.getId(), null), ErrorCode.APPENDIX_TEMPLATE_MISSING);

        assertNothingWritten(cr);
        verifyNoInteractions(storageService);
    }

    @Test
    void generate_uploadFailure_mapsToGenerationFailedAndWritesNothing() {
        ChangeRequest cr = locked(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        when(pdfService.render(any(), any())).thenReturn(PDF);
        doThrow(new IllegalStateException("r2")).when(storageService).putBytes(anyString(), any(), anyString());

        assertError(() -> tx.generateLocked(cr.getId(), null), ErrorCode.CONTRACT_GENERATION_FAILED);

        assertNothingWritten(cr);
    }

    private void assertNothingWritten(ChangeRequest cr) {
        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_GENERATING);
        assertThat(cr.getAppendixFileKey()).isNull();
        verifyNoInteractions(changeRequestRepository, activityService, eventPublisher);
    }

    private ChangeRequest locked(ProjectStep step) {
        ChangeRequest cr = ChangeRequestActionFixture.changeRequest(owner, step);
        when(guard.lockForAdmin(cr.getId())).thenReturn(cr);
        lenient().when(builder.build(any(), any(), any(), any(), any()))
                .thenReturn(new AppendixTemplateData(null, null, null, null, null, null));
        return cr;
    }
}

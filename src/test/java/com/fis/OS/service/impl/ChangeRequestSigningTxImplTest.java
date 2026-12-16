package com.fis.OS.service.impl;

import com.fis.OS.dto.event.NotificationEvent;
import com.fis.OS.entity.ChangeRequest;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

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
    private SignedPdfStore signedPdfStore;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private final User owner = ChangeRequestActionFixture.user();
    private ChangeRequestSigningTxImpl tx;

    @BeforeEach
    void setUp() {
        tx = new ChangeRequestSigningTxImpl(guard, changeRequestRepository, userRepository,
                new ProjectStateMachine(), signedPdfStore, activityService, eventPublisher,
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

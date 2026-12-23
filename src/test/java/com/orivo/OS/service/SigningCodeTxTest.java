package com.orivo.OS.service;

import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.config.SignCodeProperties;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.SigningOtpRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link SigningCodeTx} (US-119): issuing, limits, checking and voiding codes.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SigningCodeTxTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String KEY = "project/" + ID + "/contract/a.pdf";
    private static final String SHA = "c".repeat(64);
    private static final String IP = "203.0.113.5";
    private static final Instant START = Instant.parse("2026-12-23T10:00:00Z");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final SigningDocument DOCUMENT = new SigningDocument(ID, null, 2, KEY);

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ChangeRequestGuard changeRequestGuard;
    @Mock
    private SigningOtpRepository otpRepository;
    @Mock
    private NotificationPreferencePolicy preferencePolicy;
    @Mock
    private EntityManager entityManager;

    private final MutableClock clock = new MutableClock();
    private final SignCodes signCodes = new SignCodes(new MockEnvironment()
            .withProperty(SignCodes.SECRET_PROPERTY, "a-sign-code-secret-of-32-characters!!"));
    private final SignCodeProperties properties = new SignCodeProperties();
    private final User owner = user();
    private SigningCodeTx tx;

    @BeforeEach
    void setUp() {
        tx = new SigningCodeTx(projectRepository, contractRepository, changeRequestGuard, otpRepository, preferencePolicy, signCodes,
                new RequestRateLimiter(clock), properties, entityManager, clock);
    }

    // ---------- open / cooldown ----------

    @Test
    void openContract_returnsTheCurrentVersion() {
        signable(owner);

        assertThat(tx.openContract(ID, owner.getId())).isEqualTo(DOCUMENT);
    }

    @Test
    void openContract_unknownProjectAndMissingContract_notFound() {
        when(projectRepository.findById(ID)).thenReturn(Optional.empty());
        assertError(() -> tx.openContract(ID, owner.getId()), ErrorCode.PROJECT_NOT_FOUND);

        Project project = project(owner);
        when(projectRepository.findById(ID)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.empty());
        assertError(() -> tx.openContract(ID, owner.getId()), ErrorCode.CONTRACT_NOT_FOUND);
    }

    @Test
    void requireCooldownOver_refusedUntil60SecondsWithSecondsLeftRoundedUp() {
        latestCreatedAt(NOW);

        clock.advance(Duration.ofMillis(500));
        assertCooldown(() -> tx.requireCooldownOver(DOCUMENT, owner.getId()), 60);
        clock.advance(Duration.ofMillis(58_500));
        assertCooldown(() -> tx.requireCooldownOver(DOCUMENT, owner.getId()), 1);
        clock.advance(Duration.ofSeconds(1));
        tx.requireCooldownOver(DOCUMENT, owner.getId());
    }

    @Test
    void requireCooldownOver_noCodeYet_passes() {
        latestCreatedAt();

        tx.requireCooldownOver(DOCUMENT, owner.getId());
    }

    // ---------- issue ----------

    @Test
    void issue_storesHashBoundToUserDocumentAndPdf_voidingThePreviousCodeFirst() {
        signable(owner);
        latestCreatedAt();
        when(preferencePolicy.of(owner.getId())).thenReturn(EffectiveNotificationPreferences.DEFAULTS);

        IssuedSignCode issued = tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP);

        ArgumentCaptor<SigningOtp> stored = ArgumentCaptor.forClass(SigningOtp.class);
        InOrder order = inOrder(entityManager, otpRepository);
        order.verify(entityManager).refresh(any(Project.class), eq(LockModeType.PESSIMISTIC_WRITE));
        order.verify(otpRepository).voidOpen(ID, SigningOtpVoidReason.REPLACED, NOW);
        order.verify(otpRepository).saveAndFlush(stored.capture());
        SigningOtp otp = stored.getValue();
        assertThat(otp.getId()).isEqualTo(issued.otpId());
        assertThat(otp.getUserId()).isEqualTo(owner.getId());
        assertThat(otp.getProjectId()).isEqualTo(ID);
        assertThat(otp.getChangeRequestId()).isNull();
        assertThat(otp.getDocumentRevision()).isEqualTo(2);
        assertThat(otp.getSourceSha256()).isEqualTo(SHA);
        assertThat(otp.getCreatedAt()).isEqualTo(NOW);
        assertThat(otp.getExpiresAt()).isEqualTo(NOW.plusMinutes(10));
        assertThat(issued.code()).matches("[0-9]{6}");
        assertThat(otp.getCodeHash()).isNotEqualTo(issued.code()).hasSize(64);
        assertThat(signCodes.matches(otp.getId(), issued.code(), otp.getCodeHash())).isTrue();
        assertThat(issued.email()).isEqualTo(owner.getEmail());
        assertThat(issued.language()).isEqualTo(EffectiveNotificationPreferences.DEFAULTS.language());
        assertThat(issued.resendAvailableAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(issued.toString()).doesNotContain(issued.code()).doesNotContain(owner.getEmail());
    }

    @Test
    void issue_contractRegeneratedSinceTheHash_documentChangedAndNoRow() {
        signable(owner);

        assertError(() -> tx.issueForContract(new SigningDocument(ID, null, 1, KEY), owner.getId(), SHA, IP),
                ErrorCode.DOCUMENT_CHANGED);

        verify(otpRepository, never()).saveAndFlush(any());
    }

    @Test
    void issue_cooldownRecheckedUnderTheLock_noRow() {
        signable(owner);
        latestCreatedAt(NOW.minusSeconds(30));

        assertCooldown(() -> tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP), 30);

        verify(otpRepository, never()).saveAndFlush(any());
        verify(otpRepository, never()).voidOpen(any(), any(), any());
    }

    @Test
    void issue_eleventhCodeOfAUserWithinAnHour_tooManyRequests_thenAllowedAgain() {
        signable(owner);
        latestCreatedAt();
        preferences();
        for (int i = 0; i < 10; i++) {
            tx.issueForContract(DOCUMENT, owner.getId(), SHA, "203.0.113." + i);
        }

        assertThatThrownBy(() -> tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(3600);
                });
        verify(otpRepository, times(10)).saveAndFlush(any());

        clock.advance(Duration.ofHours(1));
        tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP);
        verify(otpRepository, times(11)).saveAndFlush(any());
    }

    @Test
    void issue_thirtyFirstCodeFromOneIpWithinAnHour_tooManyRequests() {
        latestCreatedAt();
        preferences();
        for (int i = 0; i < 30; i++) {
            User user = user();
            signable(user);
            tx.issueForContract(DOCUMENT, user.getId(), SHA, IP);
        }
        User next = user();
        signable(next);

        assertError(() -> tx.issueForContract(DOCUMENT, next.getId(), SHA, IP), ErrorCode.TOO_MANY_REQUESTS);
        tx.issueForContract(DOCUMENT, next.getId(), SHA, "198.51.100.1");
    }

    // ---------- limits do not consume each other ----------

    @Test
    void issue_refusedByTheUserLimit_leavesTheIpLimitUntouched() {
        properties.setMaxPerUser(1);
        properties.setMaxPerIp(2);
        latestCreatedAt();
        preferences();
        User first = user();
        signable(first);
        tx.issueForContract(DOCUMENT, first.getId(), SHA, IP);
        for (int i = 0; i < 3; i++) {
            assertError(() -> tx.issueForContract(DOCUMENT, first.getId(), SHA, IP), ErrorCode.TOO_MANY_REQUESTS);
        }
        User second = user();
        signable(second);

        tx.issueForContract(DOCUMENT, second.getId(), SHA, IP);

        verify(otpRepository, times(2)).saveAndFlush(any());
    }

    @Test
    void issue_refusedByTheIpLimit_leavesTheUserLimitUntouched() {
        properties.setMaxPerUser(2);
        properties.setMaxPerIp(1);
        latestCreatedAt();
        preferences();
        signable(owner);
        tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP);
        for (int i = 0; i < 3; i++) {
            assertError(() -> tx.issueForContract(DOCUMENT, owner.getId(), SHA, IP), ErrorCode.TOO_MANY_REQUESTS);
        }

        tx.issueForContract(DOCUMENT, owner.getId(), SHA, "198.51.100.7");

        verify(otpRepository, times(2)).saveAndFlush(any());
    }

    // ---------- Change Request appendix (US-120) ----------

    @Test
    void openAppendix_readsWithoutLockAndReturnsTheAppendixVersion() {
        ChangeRequest cr = appendixCr();
        when(changeRequestGuard.readForOwner(cr.getId(), owner.getId())).thenReturn(cr);

        assertThat(tx.openAppendix(cr.getId(), owner.getId())).isEqualTo(appendixOf(cr));

        verify(changeRequestGuard, never()).lockForOwner(any(), any());
    }

    @Test
    void issueForAppendix_bindsTheCodeToTheChangeRequest() {
        ChangeRequest cr = appendixCr();
        when(changeRequestGuard.lockForOwner(cr.getId(), owner.getId())).thenReturn(cr);
        when(otpRepository.findCreatedAt(eq(cr.getId()), eq(owner.getId()), any(Limit.class))).thenReturn(List.of());
        preferences();

        IssuedSignCode issued = tx.issueForAppendix(appendixOf(cr), owner.getId(), SHA, IP);

        ArgumentCaptor<SigningOtp> stored = ArgumentCaptor.forClass(SigningOtp.class);
        InOrder order = inOrder(changeRequestGuard, otpRepository);
        order.verify(changeRequestGuard).lockForOwner(cr.getId(), owner.getId());
        order.verify(otpRepository).voidOpen(cr.getId(), SigningOtpVoidReason.REPLACED, NOW);
        order.verify(otpRepository).saveAndFlush(stored.capture());
        assertThat(stored.getValue().getChangeRequestId()).isEqualTo(cr.getId());
        assertThat(stored.getValue().getProjectId()).isEqualTo(ID);
        assertThat(stored.getValue().getDocumentRevision()).isEqualTo(1);
        assertThat(issued.changeRequestId()).isEqualTo(cr.getId());
        assertThat(issued.crCode()).isEqualTo("CR-03");
    }

    @Test
    void issueForAppendix_regeneratedSinceTheHash_documentChangedAndNoRow() {
        ChangeRequest cr = appendixCr();
        SigningDocument hashed = appendixOf(cr);
        cr.setAppendixRevision(2);
        when(changeRequestGuard.lockForOwner(cr.getId(), owner.getId())).thenReturn(cr);

        assertError(() -> tx.issueForAppendix(hashed, owner.getId(), SHA, IP), ErrorCode.DOCUMENT_CHANGED);

        verify(otpRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"PROJECT_PAUSED", "PROJECT_CANCELLED", "CHANGE_REQUEST_CLOSED"})
    void issueForAppendix_blockedAfterTheRequestStarted_noRow(ErrorCode code) {
        ChangeRequest cr = appendixCr();
        when(changeRequestGuard.lockForOwner(cr.getId(), owner.getId())).thenThrow(new AppException(code));

        assertError(() -> tx.issueForAppendix(appendixOf(cr), owner.getId(), SHA, IP), code);

        verifyNoInteractions(otpRepository);
    }

    @Test
    void appendixCode_expiresAfterTenMinutes() {
        ChangeRequest cr = appendixCr();
        SigningDocument document = appendixOf(cr);
        SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).documentRevision(1).expiresAt(NOW.plusMinutes(10))
                .build();
        otp.setCodeHash(signCodes.hash(otp.getId(), "123456"));
        when(otpRepository.findOpenForUpdate(cr.getId(), owner.getId())).thenReturn(Optional.of(otp));
        clock.advance(Duration.ofMinutes(10));

        assertThat(tx.check(document, owner.getId(), "123456").error()).isEqualTo(ErrorCode.SIGN_CODE_EXPIRED);
        assertError(() -> tx.requireUsable(document, owner.getId(), "123456"), ErrorCode.SIGN_CODE_EXPIRED);
        assertThat(otp.getFailedAttempts()).isZero();
        assertThat(otp.getConsumedAt()).isNull();
    }

    @Test
    void check_appendix_neverFindsTheCodeOfTheContract() {
        ChangeRequest cr = appendixCr();
        when(otpRepository.findOpenForUpdate(cr.getId(), owner.getId())).thenReturn(Optional.empty());

        assertThat(tx.check(appendixOf(cr), owner.getId(), "123456").error()).isEqualTo(ErrorCode.SIGN_CODE_VOID);

        verify(otpRepository, never()).findOpenForUpdate(ID, owner.getId());
    }

    private ChangeRequest appendixCr() {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(3).project(project(owner))
                .step(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN).appendixFileKey("cr.pdf")
                .appendixRevision(1).identityVerifiedAt(NOW.minusDays(1)).build();
    }

    private static SigningDocument appendixOf(ChangeRequest cr) {
        return new SigningDocument(ID, cr.getId(), 1, "cr.pdf");
    }

    // ---------- check: the try count ----------

    @Test
    void check_correctCode_noErrorAndNoTryCounted() {
        SigningOtp otp = openCode("123456");

        assertThat(tx.check(DOCUMENT, owner.getId(), "123456")).isEqualTo(new SigningCodeTx.CodeCheck(null, 0));
        assertThat(otp.getFailedAttempts()).isZero();
        assertThat(otp.getConsumedAt()).isNull();
    }

    @Test
    void check_wrongCodes_countDownAndTheFifthVoidsTheCode() {
        SigningOtp otp = openCode("123456");

        for (int left = 4; left >= 1; left--) {
            assertThat(tx.check(DOCUMENT, owner.getId(), "000000"))
                    .isEqualTo(new SigningCodeTx.CodeCheck(ErrorCode.SIGN_CODE_INVALID, left));
            assertThat(otp.getVoidedAt()).isNull();
        }
        assertThat(tx.check(DOCUMENT, owner.getId(), "000000"))
                .isEqualTo(new SigningCodeTx.CodeCheck(ErrorCode.SIGN_CODE_INVALID, 0));

        assertThat(otp.getFailedAttempts()).isEqualTo(5);
        assertThat(otp.getVoidedAt()).isEqualTo(NOW);
        assertThat(otp.getVoidReason()).isEqualTo(SigningOtpVoidReason.TOO_MANY_ATTEMPTS);
    }

    @Test
    void check_noOpenCodeOrOtherRevision_void() {
        when(otpRepository.findOpenForUpdate(ID, owner.getId())).thenReturn(Optional.empty());
        assertThat(tx.check(DOCUMENT, owner.getId(), "123456").error()).isEqualTo(ErrorCode.SIGN_CODE_VOID);

        SigningOtp otp = openCode("123456");
        SigningDocument regenerated = new SigningDocument(ID, null, 3, KEY);
        assertThat(tx.check(regenerated, owner.getId(), "123456").error()).isEqualTo(ErrorCode.SIGN_CODE_VOID);
        assertThat(otp.getFailedAttempts()).isZero();
    }

    @Test
    void check_tenMinutesOld_expired() {
        openCode("123456");

        clock.advance(Duration.ofMinutes(10).minusMillis(1));
        assertThat(tx.check(DOCUMENT, owner.getId(), "123456").error()).isNull();
        clock.advance(Duration.ofMillis(1));
        assertThat(tx.check(DOCUMENT, owner.getId(), "123456").error()).isEqualTo(ErrorCode.SIGN_CODE_EXPIRED);
    }

    // ---------- use under the lock ----------

    @Test
    void requireUsable_returnsTheCode_orThrows() {
        SigningOtp otp = openCode("123456");
        assertThat(tx.requireUsable(DOCUMENT, owner.getId(), "123456")).isSameAs(otp);

        // replaced by a newer code meanwhile
        assertError(() -> tx.requireUsable(DOCUMENT, owner.getId(), "654321"), ErrorCode.SIGN_CODE_VOID);
        clock.advance(Duration.ofMinutes(11));
        assertError(() -> tx.requireUsable(DOCUMENT, owner.getId(), "123456"), ErrorCode.SIGN_CODE_EXPIRED);
        when(otpRepository.findOpenForUpdate(ID, owner.getId())).thenReturn(Optional.empty());
        assertError(() -> tx.requireUsable(DOCUMENT, owner.getId(), "123456"), ErrorCode.SIGN_CODE_VOID);
    }

    // ---------- send result and voiding ----------

    @Test
    void markSent_storesTheTime_falseWhenVoidedMeanwhile() {
        SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).build();
        when(otpRepository.findByIdForUpdate(otp.getId())).thenReturn(Optional.of(otp));

        assertThat(tx.markSent(otp.getId())).isTrue();
        assertThat(otp.getSentAt()).isEqualTo(NOW);
        otp.markVoid(SigningOtpVoidReason.REPLACED, NOW);
        assertThat(tx.markSent(otp.getId())).isFalse();
    }

    @Test
    void markSendFailed_voidsOnlyAnOpenCode() {
        SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).build();
        when(otpRepository.findByIdForUpdate(otp.getId())).thenReturn(Optional.of(otp));

        tx.markSendFailed(otp.getId());
        assertThat(otp.getVoidReason()).isEqualTo(SigningOtpVoidReason.SEND_FAILED);

        otp.setVoidReason(SigningOtpVoidReason.REPLACED);
        tx.markSendFailed(otp.getId());
        assertThat(otp.getVoidReason()).isEqualTo(SigningOtpVoidReason.REPLACED);
    }

    @Test
    void voidAfterDocumentChange_voidsTheOpenCode() {
        tx.voidAfterDocumentChange(ID);

        verify(otpRepository).voidOpen(ID, SigningOtpVoidReason.DOCUMENT_CHANGED, NOW);
    }

    // ---------- fixtures ----------

    private SigningOtp openCode(String code) {
        UUID id = UUID.randomUUID();
        SigningOtp otp = SigningOtp.builder().id(id).documentRevision(2).codeHash(signCodes.hash(id, code))
                .expiresAt(NOW.plusMinutes(10)).build();
        when(otpRepository.findOpenForUpdate(ID, owner.getId())).thenReturn(Optional.of(otp));
        return otp;
    }

    private void latestCreatedAt(LocalDateTime... times) {
        when(otpRepository.findCreatedAt(eq(ID), any(), any(Limit.class))).thenReturn(List.of(times));
    }

    private void preferences() {
        when(preferencePolicy.of(any())).thenReturn(EffectiveNotificationPreferences.DEFAULTS);
    }

    private Project project(User customer) {
        return Project.builder().id(ID).name("Shop").customer(customer).status(ProjectStatus.ACTIVE)
                .step(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN).identityVerifiedAt(NOW.minusDays(1)).build();
    }

    private void signable(User customer) {
        Contract contract = new Contract();
        contract.setFileKey(KEY);
        contract.setRevision(2);
        contract.setSignerInfoSubmittedAt(NOW.minusDays(2));
        when(projectRepository.findById(ID)).thenReturn(Optional.of(project(customer)));
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.of(contract));
    }

    private void assertCooldown(Runnable call, long seconds) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(RateLimitedException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SIGN_CODE_COOLDOWN);
            assertThat(e.getRetryAfterSeconds()).isEqualTo(seconds);
        });
    }

    private static void assertError(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private static User user() {
        User user = User.builder().email(UUID.randomUUID() + "@example.com").build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private static final class MutableClock extends Clock {
        private Instant now = START;

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }
    }
}

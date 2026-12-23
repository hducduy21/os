package com.orivo.OS.service;

import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.SignCodeInvalidException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of the {@link SignCodeService} facade (US-119).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SignCodeServiceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final String IP = "203.0.113.1";
    private static final byte[] PDF = {1, 2, 3};
    private static final SigningDocument DOCUMENT = new SigningDocument(ID, null, 1, "key");
    private static final LocalDateTime EXPIRES = LocalDateTime.of(2026, 12, 23, 10, 10);
    private static final IssuedSignCode ISSUED = new IssuedSignCode(UUID.randomUUID(), "012345",
            "owner@example.com", EmailLanguage.EN, ID, "Shop", null, null, EXPIRES, EXPIRES.minusMinutes(9));

    @Mock
    private SigningCodeTx signingCodeTx;
    @Mock
    private SignCodeMailer mailer;
    @Mock
    private StorageService storageService;
    @InjectMocks
    private SignCodeService service;

    @Test
    void send_hashesTheStoredPdfAndReturnsMaskedAddressOnly() {
        issuable();
        when(mailer.send(ISSUED)).thenReturn(true);
        when(signingCodeTx.markSent(ISSUED.otpId())).thenReturn(true);

        SignCodeResponse response = service.sendForContract(ID, ACTOR, IP);

        assertThat(response).isEqualTo(new SignCodeResponse(ContactMasker.email("owner@example.com"),
                Instant.parse("2026-12-23T10:10:00Z"), Instant.parse("2026-12-23T10:01:00Z")));
        assertThat(response.toString()).doesNotContain("012345").doesNotContain("owner@example.com");
        InOrder order = inOrder(signingCodeTx, mailer, storageService);
        order.verify(signingCodeTx).openContract(ID, ACTOR);
        order.verify(signingCodeTx).requireCooldownOver(DOCUMENT, ACTOR);
        order.verify(mailer).requireAvailable();
        order.verify(storageService).getObject("key");
        order.verify(signingCodeTx).issueForContract(DOCUMENT, ACTOR, Sha256.hex(PDF), IP);
        order.verify(mailer).send(ISSUED);
        order.verify(signingCodeTx).markSent(ISSUED.otpId());
    }

    @Test
    void send_mailDisabled_nothingReadOrStored() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        doThrow(new AppException(ErrorCode.MAIL_NOT_AVAILABLE)).when(mailer).requireAvailable();

        assertError(ErrorCode.MAIL_NOT_AVAILABLE);

        verifyNoInteractions(storageService);
        verify(signingCodeTx, never()).issueForContract(any(), any(), any(), any());
    }

    @Test
    void send_smtpFailure_voidsTheCode() {
        issuable();
        when(mailer.send(ISSUED)).thenReturn(false);

        assertError(ErrorCode.SIGN_CODE_SEND_FAILED);

        verify(signingCodeTx).markSendFailed(ISSUED.otpId());
        verify(signingCodeTx, never()).markSent(any());
    }

    @Test
    void send_codeVoidedWhileBeingSent_void() {
        issuable();
        when(mailer.send(ISSUED)).thenReturn(true);
        when(signingCodeTx.markSent(ISSUED.otpId())).thenReturn(false);

        assertError(ErrorCode.SIGN_CODE_VOID);
    }

    @Test
    void send_pdfMissingInStorage_contractNotFound() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        when(storageService.getObject("key")).thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND));

        assertError(ErrorCode.CONTRACT_NOT_FOUND);

        verify(mailer, never()).send(any());
    }

    @Test
    void verify_correctCode_passes() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        when(signingCodeTx.check(DOCUMENT, ACTOR, "123456")).thenReturn(new SigningCodeTx.CodeCheck(null, 0));

        service.verifyForContract(ID, ACTOR, "123456");
    }

    @Test
    void verify_blockedByGuards_noTryUsed() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenThrow(new AppException(ErrorCode.PROJECT_PAUSED));

        assertThatThrownBy(() -> service.verifyForContract(ID, ACTOR, "123456")).isInstanceOf(AppException.class);

        verify(signingCodeTx, never()).check(any(), any(), any());
    }

    @Test
    void verify_wrongCode_carriesTriesLeft() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        when(signingCodeTx.check(DOCUMENT, ACTOR, "123456"))
                .thenReturn(new SigningCodeTx.CodeCheck(ErrorCode.SIGN_CODE_INVALID, 2));

        assertThatThrownBy(() -> service.verifyForContract(ID, ACTOR, "123456"))
                .isInstanceOfSatisfying(SignCodeInvalidException.class,
                        e -> assertThat(e.getAttemptsLeft()).isEqualTo(2));
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"SIGN_CODE_EXPIRED", "SIGN_CODE_VOID"})
    void verify_unusableCode_throwsThatError(ErrorCode code) {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        when(signingCodeTx.check(DOCUMENT, ACTOR, "123456")).thenReturn(new SigningCodeTx.CodeCheck(code, 0));

        assertThatThrownBy(() -> service.verifyForContract(ID, ACTOR, "123456"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test
    void documentChanged_voidsTheCodeAndAnswersVoid() {
        AppException cause = new AppException(ErrorCode.DOCUMENT_CHANGED);

        AppException result = service.documentChanged(ID, cause);

        assertThat(result.getErrorCode()).isEqualTo(ErrorCode.SIGN_CODE_VOID);
        verify(signingCodeTx).voidAfterDocumentChange(ID);
    }

    @Test
    void sendForAppendix_hashesTheAppendixAndEmails() {
        UUID crId = UUID.randomUUID();
        SigningDocument appendix = new SigningDocument(ID, crId, 1, "cr-key");
        when(signingCodeTx.openAppendix(crId, ACTOR)).thenReturn(appendix);
        when(storageService.getObject("cr-key")).thenReturn(new StorageService.StoredObject(PDF, "application/pdf"));
        when(signingCodeTx.issueForAppendix(appendix, ACTOR, Sha256.hex(PDF), IP)).thenReturn(ISSUED);
        when(mailer.send(ISSUED)).thenReturn(true);
        when(signingCodeTx.markSent(ISSUED.otpId())).thenReturn(true);

        service.sendForAppendix(crId, ACTOR, IP);

        InOrder order = inOrder(signingCodeTx, mailer);
        order.verify(signingCodeTx).requireCooldownOver(appendix, ACTOR);
        order.verify(mailer).requireAvailable();
        order.verify(mailer).send(ISSUED);
    }

    @Test
    void sendForAppendix_pdfMissingInStorage_appendixNotFound() {
        UUID crId = UUID.randomUUID();
        when(signingCodeTx.openAppendix(crId, ACTOR)).thenReturn(new SigningDocument(ID, crId, 1, "cr-key"));
        when(storageService.getObject("cr-key")).thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND));

        assertThatThrownBy(() -> service.sendForAppendix(crId, ACTOR, IP)).isInstanceOfSatisfying(
                AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.APPENDIX_NOT_FOUND));

        verify(mailer, never()).send(any());
    }

    @Test
    void verifyForAppendix_expiredCode_refused() {
        UUID crId = UUID.randomUUID();
        SigningDocument appendix = new SigningDocument(ID, crId, 1, "cr-key");
        when(signingCodeTx.openAppendix(crId, ACTOR)).thenReturn(appendix);
        when(signingCodeTx.check(appendix, ACTOR, "123456"))
                .thenReturn(new SigningCodeTx.CodeCheck(ErrorCode.SIGN_CODE_EXPIRED, 0));

        assertThatThrownBy(() -> service.verifyForAppendix(crId, ACTOR, "123456")).isInstanceOfSatisfying(
                AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SIGN_CODE_EXPIRED));
    }

    private void issuable() {
        when(signingCodeTx.openContract(ID, ACTOR)).thenReturn(DOCUMENT);
        when(storageService.getObject("key")).thenReturn(new StorageService.StoredObject(PDF, "application/pdf"));
        when(signingCodeTx.issueForContract(DOCUMENT, ACTOR, Sha256.hex(PDF), IP)).thenReturn(ISSUED);
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> service.sendForContract(ID, ACTOR, IP))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}

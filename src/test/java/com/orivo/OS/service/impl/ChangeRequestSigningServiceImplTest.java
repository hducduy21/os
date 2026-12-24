package com.orivo.OS.service.impl;

import org.mockito.InOrder;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.service.SignCodeService;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.service.ChangeRequestSigningTx;
import com.orivo.OS.service.CustomerSignValidator;
import com.orivo.OS.service.IdentityVerificationInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ChangeRequestSigningServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestSigningServiceImplTest {

    private static final UUID CR = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final byte[] PNG = {1};

    @Mock
    private CustomerSignValidator validator;
    @Mock
    private ChangeRequestSigningTx signingTx;
    @Mock
    private SignCodeService signCodeService;
    @InjectMocks
    private ChangeRequestSigningServiceImpl service;

    private static final ClientInfo CLIENT = ClientInfo.of("203.0.113.1", "JUnit");

    @Test
    void customerSign_checksTheCodeThenSigns() {
        CustomerSignRequest request = signRequest(" 123456 ");

        service.customerSign(CR, USER, request, CLIENT);

        InOrder order = inOrder(signCodeService, signingTx);
        order.verify(signCodeService).verifyForAppendix(CR, USER, "123456");
        order.verify(signingTx).customerSign(CR, USER, PNG, "Hue", "123456", CLIENT);
    }

    @Test
    void customerSign_validationFailure_loadsAndWritesNothing() {
        when(validator.validate(null)).thenThrow(
                new FieldValidationException(ErrorCode.INVALID_SIGN_PLACE, Map.of("signPlace", "blank")));

        assertThatThrownBy(() -> service.customerSign(CR, USER, null, CLIENT))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(signingTx, signCodeService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "12345", "1234567", "12a456"})
    void customerSign_malformedCode_rejectedBeforeAnyCheck(String code) {
        CustomerSignRequest request = signRequest(code);

        assertThatThrownBy(() -> service.customerSign(CR, USER, request, CLIENT))
                .isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(signingTx, signCodeService);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class,
            names = {"SIGN_CODE_EXPIRED", "SIGN_CODE_VOID", "PROJECT_PAUSED", "CHANGE_REQUEST_CLOSED"})
    void customerSign_codeRefused_neverSigns(ErrorCode code) {
        CustomerSignRequest request = signRequest("123456");
        doThrow(new AppException(code)).when(signCodeService).verifyForAppendix(CR, USER, "123456");

        assertThatThrownBy(() -> service.customerSign(CR, USER, request, CLIENT))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));

        verifyNoInteractions(signingTx);
    }

    @Test
    void customerSign_documentChangedUnderTheLock_voidsTheCode() {
        CustomerSignRequest request = signRequest("123456");
        AppException changed = new AppException(ErrorCode.DOCUMENT_CHANGED);
        doThrow(changed).when(signingTx).customerSign(CR, USER, PNG, "Hue", "123456", CLIENT);
        when(signCodeService.documentChanged(CR, changed)).thenReturn(new AppException(ErrorCode.SIGN_CODE_VOID));

        assertThatThrownBy(() -> service.customerSign(CR, USER, request, CLIENT)).isInstanceOfSatisfying(
                AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SIGN_CODE_VOID));
    }

    @Test
    void requestSignCode_delegatesForTheAppendix() {
        service.requestSignCode(CR, USER, "203.0.113.1");

        verify(signCodeService).sendForAppendix(CR, USER, "203.0.113.1");
    }

    private CustomerSignRequest signRequest(String code) {
        CustomerSignRequest request = new CustomerSignRequest();
        request.setOtpCode(code);
        when(validator.validate(request)).thenReturn(new CustomerSignValidator.ValidatedSign(PNG, "Hue"));
        return request;
    }

    @Test
    void verifyIdentity_passesTheValidatedInputAndReturnsTheTransactionResult() {
        IdentityVerificationRequest request = IdentityVerificationRequest.builder()
                .method("IN_PERSON").note("  seen the ID card  ").documentRevision(2).build();
        when(signingTx.verifyIdentity(CR, USER,
                new IdentityVerificationInput(IdentityVerificationMethod.IN_PERSON, "seen the ID card", 2)))
                .thenReturn(true);

        assertThat(service.verifyIdentity(CR, USER, request)).isTrue();
    }

    @Test
    void verifyIdentity_invalidBody_loadsAndWritesNothing() {
        IdentityVerificationRequest blank = IdentityVerificationRequest.builder()
                .method("EMAIL").note(" ").build();

        for (IdentityVerificationRequest request : new IdentityVerificationRequest[]{null, blank}) {
            assertThatThrownBy(() -> service.verifyIdentity(CR, USER, request))
                    .isInstanceOf(FieldValidationException.class);
        }

        verifyNoInteractions(signingTx);
    }

    @Test
    void orivoSign_passesTheDecodedPngToTheTransaction() throws IOException {
        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(5, 5, 0xFF000000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        OrivoSignRequest request = new OrivoSignRequest();
        request.setSignatureImage(Base64.getEncoder().encodeToString(out.toByteArray()));

        service.orivoSign(CR, USER, request);

        verify(signingTx).orivoSign(CR, USER, out.toByteArray());
    }

    @Test
    void orivoSign_missingOrInvalidSignature_loadsAndWritesNothing() {
        OrivoSignRequest invalid = new OrivoSignRequest();
        invalid.setSignatureImage("not-a-png");

        for (OrivoSignRequest request : new OrivoSignRequest[]{null, new OrivoSignRequest(), invalid}) {
            assertThatThrownBy(() -> service.orivoSign(CR, USER, request)).isInstanceOf(AppException.class)
                    .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE);
        }

        verifyNoInteractions(signingTx);
    }
}

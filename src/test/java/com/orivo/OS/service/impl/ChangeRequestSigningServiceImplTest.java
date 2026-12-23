package com.orivo.OS.service.impl;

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

    @Mock
    private CustomerSignValidator validator;
    @Mock
    private ChangeRequestSigningTx signingTx;
    @InjectMocks
    private ChangeRequestSigningServiceImpl service;

    @Test
    void customerSign_passesTheValidatedValues() {
        CustomerSignRequest request = new CustomerSignRequest();
        byte[] png = {1};
        when(validator.validate(request)).thenReturn(new CustomerSignValidator.ValidatedSign(png, "Hue"));

        service.customerSign(CR, USER, request);

        verify(signingTx).customerSign(CR, USER, png, "Hue");
    }

    @Test
    void customerSign_validationFailure_loadsAndWritesNothing() {
        when(validator.validate(null)).thenThrow(
                new FieldValidationException(ErrorCode.INVALID_SIGN_PLACE, Map.of("signPlace", "blank")));

        assertThatThrownBy(() -> service.customerSign(CR, USER, null)).isInstanceOf(FieldValidationException.class);

        verifyNoInteractions(signingTx);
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

package com.fis.OS.service.impl;

import com.fis.OS.dto.request.CustomerSignRequest;
import com.fis.OS.dto.request.FisSignRequest;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.FieldValidationException;
import com.fis.OS.service.ChangeRequestSigningTx;
import com.fis.OS.service.CustomerSignValidator;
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
    void verifyIdentity_returnsTheTransactionResult() {
        when(signingTx.verifyIdentity(CR, USER)).thenReturn(true);

        assertThat(service.verifyIdentity(CR, USER)).isTrue();
    }

    @Test
    void fisSign_passesTheDecodedPngToTheTransaction() throws IOException {
        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(5, 5, 0xFF000000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        FisSignRequest request = new FisSignRequest();
        request.setSignatureImage(Base64.getEncoder().encodeToString(out.toByteArray()));

        service.fisSign(CR, USER, request);

        verify(signingTx).fisSign(CR, USER, out.toByteArray());
    }

    @Test
    void fisSign_missingOrInvalidSignature_loadsAndWritesNothing() {
        FisSignRequest invalid = new FisSignRequest();
        invalid.setSignatureImage("not-a-png");

        for (FisSignRequest request : new FisSignRequest[]{null, new FisSignRequest(), invalid}) {
            assertThatThrownBy(() -> service.fisSign(CR, USER, request)).isInstanceOf(AppException.class)
                    .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE);
        }

        verifyNoInteractions(signingTx);
    }
}

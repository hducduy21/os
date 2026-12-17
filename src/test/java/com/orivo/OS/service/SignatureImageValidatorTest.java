package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link SignatureImageValidator}.
 *
 * @author Claude Code
 */
class SignatureImageValidatorTest {

    @Test
    void validate_drawnPng_returnsBytes_withOrWithoutDataUrl() {
        byte[] png = SignatureImageTestPng.drawn();

        assertThat(SignatureImageValidator.validate(b64(png))).isEqualTo(png);
        assertThat(SignatureImageValidator.validate("  DATA:image/PNG;base64," + b64(png) + " ")).isEqualTo(png);
        assertThat(SignatureImageValidator.validate(Base64.getMimeEncoder().encodeToString(png))).isEqualTo(png);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void validate_missing_rejected(String value) {
        assertInvalid(value, "must not be blank");
    }

    @Test
    void validate_dataUrlWithoutPayload_rejected() {
        assertInvalid("data:image/png;base64,", "must be a PNG image");
    }

    @Test
    void validate_brokenBase64_rejected() {
        assertInvalid("A", "must be base64-encoded");
    }

    @Test
    void validate_notPng_rejected() {
        byte[] jpegLike = new byte[40];
        jpegLike[0] = (byte) 0xFF;
        jpegLike[1] = (byte) 0xD8;

        assertInvalid(b64(jpegLike), "must be a PNG image");
        assertInvalid(b64(SignatureImageValidator.PNG_MAGIC), "must be a PNG image");
    }

    @Test
    void validate_overLimit_rejected() {
        byte[] big = new byte[SignatureImageValidator.MAX_IMAGE_BYTES + 100];
        System.arraycopy(SignatureImageValidator.PNG_MAGIC, 0, big, 0, 8);

        assertInvalid(b64(big), "must be at most 200 KB");
    }

    @Test
    void validate_unsupportedDimensions_rejectedFromHeader() {
        byte[] png = SignatureImageTestPng.drawn();
        byte[] wide = Arrays.copyOf(png, png.length);
        ByteBuffer.wrap(wide).putInt(16, SignatureImageValidator.MAX_IMAGE_SIDE + 1);
        byte[] zero = Arrays.copyOf(png, png.length);
        ByteBuffer.wrap(zero).putInt(20, 0);

        assertInvalid(b64(wide), "has unsupported dimensions");
        assertInvalid(b64(zero), "has unsupported dimensions");
    }

    @Test
    void validate_corruptBody_rejected() {
        byte[] png = SignatureImageTestPng.drawn();
        byte[] corrupt = Arrays.copyOf(png, 40);

        assertInvalid(b64(corrupt), "must be a readable PNG image");
    }

    @Test
    void validate_blankImage_rejected() {
        assertInvalid(b64(SignatureImageTestPng.encode(
                SignatureImageTestPng.blank(10, 10, BufferedImage.TYPE_INT_RGB))), "must not be empty");
        assertInvalid(b64(SignatureImageTestPng.encode(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB))),
                "must not be empty");
    }

    @Test
    void validate_nearWhiteStrokeOnly_rejectedButGreyAccepted() {
        BufferedImage nearWhite = SignatureImageTestPng.blank(10, 10, BufferedImage.TYPE_INT_RGB);
        nearWhite.setRGB(3, 3, 0xFFF5F5F5);
        BufferedImage grey = SignatureImageTestPng.blank(10, 10, BufferedImage.TYPE_INT_RGB);
        grey.setRGB(3, 3, 0xFFF4F5F5);

        assertInvalid(b64(SignatureImageTestPng.encode(nearWhite)), "must not be empty");
        assertThat(SignatureImageValidator.validate(b64(SignatureImageTestPng.encode(grey)))).isNotEmpty();
    }

    @Test
    void validate_errorNeverEchoesValue() {
        assertThatThrownBy(() -> SignatureImageValidator.validate("secret-value-xyz"))
                .isInstanceOf(FieldValidationException.class)
                .satisfies(e -> assertThat(e.toString() + ((FieldValidationException) e).getFieldErrors())
                        .doesNotContain("secret-value-xyz"));
    }

    private static void assertInvalid(String value, String reason) {
        assertThatThrownBy(() -> SignatureImageValidator.validate(value))
                .isInstanceOfSatisfying(FieldValidationException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE);
                    assertThat(e.getFieldErrors()).containsEntry("signatureImage", reason);
                });
    }

    private static String b64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}

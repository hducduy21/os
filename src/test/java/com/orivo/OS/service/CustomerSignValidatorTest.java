package com.orivo.OS.service;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link CustomerSignValidator}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class CustomerSignValidatorTest {

    private static final int BLACK = 0xFF000000;

    @Mock
    private PdfOverlayService pdfOverlayService;
    @InjectMocks
    private CustomerSignValidator validator;

    @Test
    void validateSignature_drawnPng_returnsDecodedBytes_withOrWithoutDataUrl() {
        byte[] png = drawn(10, 10);

        assertThat(CustomerSignValidator.validateSignature(b64(png))).isEqualTo(png);
        assertThat(CustomerSignValidator.validateSignature("  DATA:image/PNG;base64," + b64(png) + " "))
                .isEqualTo(png);
        assertThat(CustomerSignValidator.validateSignature(Base64.getMimeEncoder().encodeToString(png)))
                .isEqualTo(png);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void validateSignature_missing_rejected(String value) {
        assertSignature(value, "must not be blank");
    }

    @Test
    void validateSignature_dataUrlWithoutPayload_rejected() {
        assertSignature("data:image/png;base64,", "must be a PNG image");
    }

    @Test
    void validateSignature_brokenBase64_rejected() {
        assertSignature("A", "must be base64-encoded");
    }

    @Test
    void validateSignature_notPng_rejected() {
        byte[] jpegLike = new byte[40];
        jpegLike[0] = (byte) 0xFF;
        jpegLike[1] = (byte) 0xD8;

        assertSignature(b64(jpegLike), "must be a PNG image");
        assertSignature(b64(CustomerSignValidator.PNG_MAGIC), "must be a PNG image");
    }

    @Test
    void validateSignature_exactly200Kb_accepted() {
        byte[] png = Arrays.copyOf(drawn(10, 10), CustomerSignValidator.MAX_IMAGE_BYTES);

        assertThat(CustomerSignValidator.validateSignature(b64(png))).hasSize(200 * 1024);
    }

    @ParameterizedTest
    @ValueSource(ints = {200 * 1024 + 1, 300 * 1024})
    void validateSignature_over200Kb_rejected(int size) {
        assertSignature(b64(Arrays.copyOf(drawn(10, 10), size)), "must be at most 200 KB");
    }

    @Test
    void validateSignature_maxSide_accepted() {
        byte[] png = drawn(CustomerSignValidator.MAX_IMAGE_SIDE, 1);

        assertThat(CustomerSignValidator.validateSignature(b64(png))).isEqualTo(png);
    }

    @ParameterizedTest
    @CsvSource({"0,10", "10,0", "4097,1", "1,4097", "4096,2049", "-1,10"})
    void validateSignature_unsupportedHeaderDimensions_rejectedBeforeDecoding(int width, int height) {
        byte[] png = drawn(10, 10);
        ByteBuffer.wrap(png).putInt(16, width).putInt(20, height);

        assertSignature(b64(png), "has unsupported dimensions");
    }

    @Test
    void validateSignature_truncatedPng_rejected() {
        assertSignature(b64(Arrays.copyOf(drawn(10, 10), 30)), "must be a readable PNG image");
    }

    @ParameterizedTest
    @ValueSource(ints = {0x00000000, 0x00FF0000, 0xFFFFFFFF, 0xFFF5F5F5})
    void validateSignature_emptyImage_rejected(int argb) {
        assertSignature(b64(filled(10, 10, argb, BufferedImage.TYPE_INT_ARGB)), "must not be empty");
    }

    @Test
    void validateSignature_whiteImageWithoutAlpha_rejected() {
        assertSignature(b64(filled(10, 10, 0xFFFFFF, BufferedImage.TYPE_INT_RGB)), "must not be empty");
    }

    @ParameterizedTest
    @ValueSource(ints = {0xFFF4FFFF, 0xFFFFF4FF, 0xFFFFFFF4, 0x80000000})
    void validateSignature_singleNonWhitePixel_accepted(int argb) {
        BufferedImage image = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(4, 4, argb);
        byte[] png = encode(image);

        assertThat(CustomerSignValidator.validateSignature(b64(png))).isEqualTo(png);
    }

    @Test
    void normalizeSignPlace_nfcNormalisedAndStripped() {
        when(pdfOverlayService.canRender(anyString())).thenReturn(true);

        // "a" + combining acute -> precomposed
        assertThat(validator.normalizeSignPlace("  Há Noi \n")).isEqualTo("Há Noi");
        verify(pdfOverlayService).canRender("Há Noi");
    }

    @Test
    void normalizeSignPlace_thirtyCodePointsAfterNormalisationAndTrim_accepted() {
        when(pdfOverlayService.canRender(anyString())).thenReturn(true);

        // 60 chars decomposed -> 30 precomposed; surrounding blanks do not count
        assertThat(validator.normalizeSignPlace(" " + "a\u0301".repeat(30) + " ")).isEqualTo("\u00e1".repeat(30));
        // surrogate pairs count as one code point
        assertThat(validator.normalizeSignPlace("\uD83D\uDE00".repeat(30))).hasSize(60);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void normalizeSignPlace_blank_rejected(String value) {
        assertPlace(value, "must not be blank");
        verifyNoInteractions(pdfOverlayService);
    }

    @ParameterizedTest
    @ValueSource(ints = {31, 100})
    void normalizeSignPlace_overThirtyCharacters_rejected(int length) {
        assertPlace("a".repeat(length), "must be at most 30 characters");
        verifyNoInteractions(pdfOverlayService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ha\nNoi", "Ha\tNoi", "Ha\u0000Noi", "Ha Noi", "Ha Noi"})
    void normalizeSignPlace_controlCharacters_rejected(String value) {
        assertPlace(value, "must not contain control characters");
        verifyNoInteractions(pdfOverlayService);
    }

    @Test
    void normalizeSignPlace_notRenderable_rejected() {
        assertPlace("東京", "contains characters that cannot be printed");
    }

    @Test
    void validate_valid_returnsPngAndPlace() {
        when(pdfOverlayService.canRender("Da Nang")).thenReturn(true);
        byte[] png = drawn(10, 10);

        CustomerSignValidator.ValidatedSign result = validator.validate(new CustomerSignRequest(b64(png), true,
                " Da Nang ", "123456"));

        assertThat(result.png()).isEqualTo(png);
        assertThat(result.signPlace()).isEqualTo("Da Nang");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = false)
    void validate_notAgreed_rejected(Boolean agreed) {
        assertError(() -> validator.validate(new CustomerSignRequest(b64(drawn(10, 10)), agreed, "Hue", "123456")),
                ErrorCode.INVALID_SIGNATURE, "agreed", "must be true");
        verifyNoInteractions(pdfOverlayService);
    }

    @Test
    void validate_nullRequest_reportsSignatureFirst() {
        assertError(() -> validator.validate(null),
                ErrorCode.INVALID_SIGNATURE, "signatureImage", "must not be blank");
    }

    @Test
    void validate_badPlaceOnly_reportsSignPlace() {
        assertError(() -> validator.validate(new CustomerSignRequest(b64(drawn(10, 10)), true, " ", "123456")),
                ErrorCode.INVALID_SIGN_PLACE, "signPlace", "must not be blank");
    }

    private void assertSignature(String value, String reason) {
        assertError(() -> CustomerSignValidator.validateSignature(value),
                ErrorCode.INVALID_SIGNATURE, "signatureImage", reason);
    }

    private void assertPlace(String value, String reason) {
        assertError(() -> validator.normalizeSignPlace(value),
                ErrorCode.INVALID_SIGN_PLACE, "signPlace", reason);
    }

    private static void assertError(Runnable call, ErrorCode code, String field, String reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(FieldValidationException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(code);
            assertThat(e.getFieldErrors()).containsExactly(java.util.Map.entry(field, reason));
        });
    }

    private static String b64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] drawn(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, BLACK);
        return encode(image);
    }

    private static byte[] filled(int width, int height, int argb, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, argb);
            }
        }
        return encode(image);
    }

    private static byte[] encode(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

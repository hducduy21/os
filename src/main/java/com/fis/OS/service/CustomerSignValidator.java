package com.fis.OS.service;

import com.fis.OS.dto.request.CustomerSignRequest;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.FieldValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

/**
 * Validation of the owner's contract signature request before anything is loaded or changed (US-21,
 * SD-epic-3 §13, §20.2):
 * <ul>
 *   <li>{@code signatureImage}: base64 (an optional {@code data:image/png;base64,} prefix is accepted), PNG magic
 *       bytes, at most {@value #MAX_IMAGE_BYTES} bytes decoded, at most {@value #MAX_IMAGE_SIDE} px per side and
 *       {@value #MAX_IMAGE_PIXELS} px in total (checked from the header before decoding), decodable, and not blank
 *       (at least one pixel that is neither transparent nor near-white);</li>
 *   <li>{@code agreed}: must be {@code true};</li>
 *   <li>{@code signPlace}: NFC-normalised, trimmed, 1..{@value #MAX_SIGN_PLACE_LENGTH} characters (code points),
 *       no control/line-separator characters, and printable by the overlay font
 *       ({@link PdfOverlayService#canRender(String)}; e.g. CJK and emoji are rejected).</li>
 * </ul>
 * Signature/agreement problems -> 400 {@link ErrorCode#INVALID_SIGNATURE}; place problems -> 400
 * {@link ErrorCode#INVALID_SIGN_PLACE}; both with {@code data.fieldErrors}. Reasons never echo the values.
 * Signature problems are reported first.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomerSignValidator {

    public static final String SIGNATURE_IMAGE_FIELD = "signatureImage";
    public static final String AGREED_FIELD = "agreed";
    public static final String SIGN_PLACE_FIELD = "signPlace";

    /** Maximum decoded PNG size (200 KB). */
    public static final int MAX_IMAGE_BYTES = 200 * 1024;
    /** Maximum width or height of the PNG in pixels. */
    public static final int MAX_IMAGE_SIDE = 4096;
    /** Maximum number of pixels of the PNG (guards against decompression bombs). */
    public static final long MAX_IMAGE_PIXELS = 8L * 1024 * 1024;
    /**
     * Maximum length of the place of signing: a city name (decision 2026-12-05, BUG-033); the column
     * {@code contracts.sign_place VARCHAR(100)} is unchanged.
     */
    public static final int MAX_SIGN_PLACE_LENGTH = 30;
    /** A channel value at or above this counts as white when detecting an empty signature. */
    static final int NEAR_WHITE = 245;

    static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    static final String DATA_URL_PREFIX = "data:image/png;base64,";

    private final PdfOverlayService pdfOverlayService;

    /**
     * Validated signature request.
     *
     * @param png       the decoded PNG bytes
     * @param signPlace the normalised place of signing
     */
    public record ValidatedSign(byte[] png, String signPlace) {
    }

    /**
     * Validates the request.
     *
     * @param request the request; null counts as every field missing
     * @return the decoded PNG and the normalised place
     * @throws FieldValidationException {@code INVALID_SIGNATURE} or {@code INVALID_SIGN_PLACE} (400)
     */
    public ValidatedSign validate(CustomerSignRequest request) {
        log.info("validate - start");
        CustomerSignRequest body = request == null ? new CustomerSignRequest() : request;
        byte[] png = validateSignature(body.getSignatureImage());
        if (!Boolean.TRUE.equals(body.getAgreed())) {
            throw new FieldValidationException(ErrorCode.INVALID_SIGNATURE,
                    Map.of(AGREED_FIELD, "must be true"));
        }
        String place = normalizeSignPlace(body.getSignPlace());
        log.info("validate - end: pngBytes={}, placeLength={}", png.length, place.length());
        return new ValidatedSign(png, place);
    }

    /**
     * Decodes and checks the signature image.
     *
     * @param signatureImage base64 PNG, optionally as a data URL
     * @return the PNG bytes
     * @throws FieldValidationException {@code INVALID_SIGNATURE}
     */
    public static byte[] validateSignature(String signatureImage) {
        if (signatureImage == null || signatureImage.isBlank()) {
            throw signatureError("must not be blank");
        }
        String encoded = signatureImage.strip();
        if (encoded.regionMatches(true, 0, DATA_URL_PREFIX, 0, DATA_URL_PREFIX.length())) {
            encoded = encoded.substring(DATA_URL_PREFIX.length());
        }
        // cheap upper bound before decoding: 4 base64 chars per 3 bytes
        if ((long) encoded.length() * 3 / 4 > MAX_IMAGE_BYTES + 3L) {
            throw signatureError("must be at most 200 KB");
        }
        byte[] png;
        try {
            png = Base64.getMimeDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw signatureError("must be base64-encoded");
        }
        if (png.length > MAX_IMAGE_BYTES) {
            throw signatureError("must be at most 200 KB");
        }
        if (png.length < 24 || !Arrays.equals(Arrays.copyOf(png, PNG_MAGIC.length), PNG_MAGIC)) {
            throw signatureError("must be a PNG image");
        }
        long width = readInt(png, 16);
        long height = readInt(png, 20);
        if (width <= 0 || height <= 0 || width > MAX_IMAGE_SIDE || height > MAX_IMAGE_SIDE
                || width * height > MAX_IMAGE_PIXELS) {
            throw signatureError("has unsupported dimensions");
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            image = null;
        }
        if (image == null) {
            throw signatureError("must be a readable PNG image");
        }
        if (isBlank(image)) {
            throw signatureError("must not be empty");
        }
        return png;
    }

    /**
     * Normalises and checks the place of signing.
     *
     * @param signPlace the raw value
     * @return the NFC-normalised, trimmed value
     * @throws FieldValidationException {@code INVALID_SIGN_PLACE}
     */
    public String normalizeSignPlace(String signPlace) {
        if (signPlace == null) {
            throw placeError("must not be blank");
        }
        String place = Normalizer.normalize(signPlace, Normalizer.Form.NFC).strip();
        if (place.isEmpty()) {
            throw placeError("must not be blank");
        }
        if (place.codePointCount(0, place.length()) > MAX_SIGN_PLACE_LENGTH) {
            throw placeError("must be at most " + MAX_SIGN_PLACE_LENGTH + " characters");
        }
        if (place.codePoints().anyMatch(CustomerSignValidator::isForbiddenCodePoint)) {
            throw placeError("must not contain control characters");
        }
        if (!pdfOverlayService.canRender(place)) {
            throw placeError("contains characters that cannot be printed");
        }
        return place;
    }

    private static boolean isForbiddenCodePoint(int cp) {
        int type = Character.getType(cp);
        return Character.isISOControl(cp) || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR;
    }

    /**
     * True if every pixel is transparent or near-white.
     *
     * @param image the decoded image
     * @return whether nothing was drawn
     */
    static boolean isBlank(BufferedImage image) {
        boolean hasAlpha = image.getColorModel().hasAlpha();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int alpha = hasAlpha ? (argb >>> 24) : 0xFF;
                if (alpha == 0) {
                    continue;
                }
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                if (r < NEAR_WHITE || g < NEAR_WHITE || b < NEAR_WHITE) {
                    return false;
                }
            }
        }
        return true;
    }

    private static long readInt(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
    }

    private static FieldValidationException signatureError(String reason) {
        return new FieldValidationException(ErrorCode.INVALID_SIGNATURE,
                Map.of(SIGNATURE_IMAGE_FIELD, reason));
    }

    private static FieldValidationException placeError(String reason) {
        return new FieldValidationException(ErrorCode.INVALID_SIGN_PLACE,
                Map.of(SIGN_PLACE_FIELD, reason));
    }
}

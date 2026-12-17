package com.orivo.OS.service;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.text.Normalizer;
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
 * The image rules live in {@link SignatureImageValidator} (shared with the Orivo signature, US-23).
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

    public static final String SIGNATURE_IMAGE_FIELD = SignatureImageValidator.SIGNATURE_IMAGE_FIELD;
    public static final String AGREED_FIELD = "agreed";
    public static final String SIGN_PLACE_FIELD = "signPlace";

    /** Maximum decoded PNG size (200 KB); see {@link SignatureImageValidator#MAX_IMAGE_BYTES}. */
    public static final int MAX_IMAGE_BYTES = SignatureImageValidator.MAX_IMAGE_BYTES;
    /** Maximum width or height of the PNG in pixels; see {@link SignatureImageValidator#MAX_IMAGE_SIDE}. */
    public static final int MAX_IMAGE_SIDE = SignatureImageValidator.MAX_IMAGE_SIDE;
    /** Maximum number of pixels of the PNG; see {@link SignatureImageValidator#MAX_IMAGE_PIXELS}. */
    public static final long MAX_IMAGE_PIXELS = SignatureImageValidator.MAX_IMAGE_PIXELS;
    /**
     * Maximum length of the place of signing: a city name (decision 2026-12-05, BUG-033); the column
     * {@code contracts.sign_place VARCHAR(100)} is unchanged.
     */
    public static final int MAX_SIGN_PLACE_LENGTH = 30;
    /** A channel value at or above this counts as white when detecting an empty signature. */
    static final int NEAR_WHITE = SignatureImageValidator.NEAR_WHITE;

    static final byte[] PNG_MAGIC = SignatureImageValidator.PNG_MAGIC;
    static final String DATA_URL_PREFIX = SignatureImageValidator.DATA_URL_PREFIX;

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
     * Decodes and checks the signature image; delegates to {@link SignatureImageValidator#validate(String)} (rules
     * shared with the Orivo signature, US-23).
     *
     * @param signatureImage base64 PNG, optionally as a data URL
     * @return the PNG bytes
     * @throws FieldValidationException {@code INVALID_SIGNATURE}
     */
    public static byte[] validateSignature(String signatureImage) {
        return SignatureImageValidator.validate(signatureImage);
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
     * True if every pixel is transparent or near-white; delegates to {@link SignatureImageValidator}.
     *
     * @param image the decoded image
     * @return whether nothing was drawn
     */
    static boolean isBlank(BufferedImage image) {
        return SignatureImageValidator.isBlank(image);
    }

    private static FieldValidationException placeError(String reason) {
        return new FieldValidationException(ErrorCode.INVALID_SIGN_PLACE,
                Map.of(SIGN_PLACE_FIELD, reason));
    }
}

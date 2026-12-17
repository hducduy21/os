package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

/**
 * Rules for a drawn contract signature image, shared by the owner's signature (US-21,
 * {@link CustomerSignValidator}) and the Orivo signature (US-23, SD-epic-3 §22.3): base64 (an optional
 * {@code data:image/png;base64,} prefix is accepted, case-insensitive), PNG magic bytes, at most
 * {@value #MAX_IMAGE_BYTES} bytes decoded, at most {@value #MAX_IMAGE_SIDE} px per side and {@value #MAX_IMAGE_PIXELS}
 * px in total (read from the IHDR header before decoding), decodable, and not blank (at least one pixel that is
 * neither transparent nor near-white). Any failure -> 400 {@link ErrorCode#INVALID_SIGNATURE} with
 * {@code data.fieldErrors.signatureImage}; reasons never echo the value. Pure static, no dependency.
 *
 * @author Claude Code
 */
public final class SignatureImageValidator {

    /** Field name used in {@code fieldErrors}. */
    public static final String SIGNATURE_IMAGE_FIELD = "signatureImage";
    /** Maximum decoded PNG size (200 KB). */
    public static final int MAX_IMAGE_BYTES = 200 * 1024;
    /** Maximum width or height of the PNG in pixels. */
    public static final int MAX_IMAGE_SIDE = 4096;
    /** Maximum number of pixels of the PNG (guards against decompression bombs). */
    public static final long MAX_IMAGE_PIXELS = 8L * 1024 * 1024;
    /** A channel value at or above this counts as white when detecting an empty signature. */
    static final int NEAR_WHITE = 245;

    static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    static final String DATA_URL_PREFIX = "data:image/png;base64,";

    private SignatureImageValidator() {
    }

    /**
     * Decodes and checks the signature image.
     *
     * @param signatureImage base64 PNG, optionally as a data URL
     * @return the PNG bytes
     * @throws FieldValidationException {@code INVALID_SIGNATURE} (400)
     */
    public static byte[] validate(String signatureImage) {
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
}

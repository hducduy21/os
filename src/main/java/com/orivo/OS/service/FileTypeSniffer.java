package com.orivo.OS.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Detects the real type of an uploaded file from its leading (magic) bytes (US-12, SD-epic-1 §3 US-12).
 * Pure, dependency-free helper: PNG {@code 89 50 4E 47 0D 0A 1A 0A}, JPEG {@code FF D8 FF},
 * PDF {@code %PDF-} at offset 0. Every upload path that accepts images/PDFs (project references, avatars,
 * epic-4 change-request attachments) must use it together with {@link FileNames}.
 *
 * @author Claude Code
 */
public final class FileTypeSniffer {

    /** Number of leading bytes inspected. */
    public static final int HEADER_LENGTH = 8;

    private static final byte[] PNG_MAGIC = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PDF_MAGIC = {0x25, 0x50, 0x44, 0x46, 0x2D};

    /**
     * A file type recognised by its magic bytes, with the canonical MIME type and storage key extension.
     *
     * @author Claude Code
     */
    public enum DetectedType {
        /** PNG image. */
        PNG("image/png", ".png"),
        /** JPEG image (stored as {@code .jpg}). */
        JPEG("image/jpeg", ".jpg"),
        /** PDF document. */
        PDF("application/pdf", ".pdf");

        private final String mimeType;
        private final String extension;

        DetectedType(String mimeType, String extension) {
            this.mimeType = mimeType;
            this.extension = extension;
        }

        /**
         * Canonical MIME type stored on the object.
         *
         * @return the MIME type, e.g. {@code image/jpeg}
         */
        public String mimeType() {
            return mimeType;
        }

        /**
         * Storage key extension including the dot.
         *
         * @return the extension, e.g. {@code .jpg}
         */
        public String extension() {
            return extension;
        }
    }

    private FileTypeSniffer() {
    }

    /**
     * Detects the type from the leading bytes of a file. Only the first {@link #HEADER_LENGTH} bytes are used;
     * a shorter array is checked as far as it goes.
     *
     * @param header the leading bytes (may be null or shorter than 8 bytes)
     * @return the detected type, or empty if the bytes match no known signature
     */
    public static Optional<DetectedType> detect(byte[] header) {
        if (header == null) {
            return Optional.empty();
        }
        if (startsWith(header, PNG_MAGIC)) {
            return Optional.of(DetectedType.PNG);
        }
        if (startsWith(header, JPEG_MAGIC)) {
            return Optional.of(DetectedType.JPEG);
        }
        if (startsWith(header, PDF_MAGIC)) {
            return Optional.of(DetectedType.PDF);
        }
        return Optional.empty();
    }

    /**
     * Reads the first {@link #HEADER_LENGTH} bytes of an uploaded part and detects its type.
     *
     * @param file the uploaded part
     * @return the detected type, or empty if unknown
     * @throws IOException if the part cannot be read
     */
    public static Optional<DetectedType> detect(MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) {
            return detect(in.readNBytes(HEADER_LENGTH));
        }
    }

    /**
     * Normalises a declared {@code Content-Type} for comparison with a detected type: parameters
     * ({@code ;charset=...}) dropped, trimmed, lower-cased, {@code image/jpg} and {@code image/pjpeg}
     * treated as {@code image/jpeg}.
     *
     * @param declared the declared content type (may be null)
     * @return the normalised MIME type, or null if none was declared
     */
    public static String normalizeDeclared(String declared) {
        if (declared == null) {
            return null;
        }
        int semicolon = declared.indexOf(';');
        String mime = (semicolon >= 0 ? declared.substring(0, semicolon) : declared).strip().toLowerCase(Locale.ROOT);
        if (mime.isEmpty()) {
            return null;
        }
        if ("image/jpg".equals(mime) || "image/pjpeg".equals(mime)) {
            return DetectedType.JPEG.mimeType();
        }
        return mime;
    }

    /**
     * Whether a declared content type names the detected type ({@code image/jpg} counts as JPEG).
     *
     * @param declared the declared content type (may be null)
     * @param detected the detected type (may be null)
     * @return true only if both are present and equal after normalisation
     */
    public static boolean matchesDeclared(String declared, DetectedType detected) {
        return detected != null && detected.mimeType().equals(normalizeDeclared(declared));
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length
                && Arrays.equals(data, 0, prefix.length, prefix, 0, prefix.length);
    }
}

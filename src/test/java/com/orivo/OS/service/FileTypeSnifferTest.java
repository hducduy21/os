package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileTypeSnifferTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PDF = {0x25, 0x50, 0x44, 0x46, 0x2D};

    @Test
    void detect_png() {
        assertThat(FileTypeSniffer.detect(PNG)).contains(FileTypeSniffer.DetectedType.PNG);
        assertThat(FileTypeSniffer.DetectedType.PNG.mimeType()).isEqualTo("image/png");
        assertThat(FileTypeSniffer.DetectedType.PNG.extension()).isEqualTo(".png");
    }

    @Test
    void detect_jpeg_usesJpgExtension() {
        assertThat(FileTypeSniffer.detect(JPEG)).contains(FileTypeSniffer.DetectedType.JPEG);
        assertThat(FileTypeSniffer.DetectedType.JPEG.mimeType()).isEqualTo("image/jpeg");
        assertThat(FileTypeSniffer.DetectedType.JPEG.extension()).isEqualTo(".jpg");
    }

    @Test
    void detect_pdf() {
        assertThat(FileTypeSniffer.detect(PDF)).contains(FileTypeSniffer.DetectedType.PDF);
        assertThat(FileTypeSniffer.DetectedType.PDF.mimeType()).isEqualTo("application/pdf");
        assertThat(FileTypeSniffer.DetectedType.PDF.extension()).isEqualTo(".pdf");
    }

    @Test
    void detect_longerHeaderStillMatches() {
        assertThat(FileTypeSniffer.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 0x4A, 0x46}))
                .contains(FileTypeSniffer.DetectedType.JPEG);
    }

    @Test
    void detect_emptyNullAndShortInputs_areUnknown() {
        assertThat(FileTypeSniffer.detect(new byte[0])).isEmpty();
        assertThat(FileTypeSniffer.detect((byte[]) null)).isEmpty();
        assertThat(FileTypeSniffer.detect(new byte[]{(byte) 0x89, 0x50, 0x4E})).isEmpty();      // truncated PNG
        assertThat(FileTypeSniffer.detect(new byte[]{(byte) 0xFF, (byte) 0xD8})).isEmpty();      // truncated JPEG
        assertThat(FileTypeSniffer.detect(new byte[]{0x25, 0x50, 0x44, 0x46})).isEmpty();        // "%PDF" without '-'
    }

    @Test
    void detect_unknownBytes() {
        assertThat(FileTypeSniffer.detect("MZ\u0090\u0000".getBytes())).isEmpty();
        assertThat(FileTypeSniffer.detect("GIF89a..".getBytes())).isEmpty();
        assertThat(FileTypeSniffer.detect("hello world".getBytes())).isEmpty();
    }

    @Test
    void detect_magicNotAtOffsetZero_isUnknown() {
        assertThat(FileTypeSniffer.detect(new byte[]{0, 0x25, 0x50, 0x44, 0x46, 0x2D})).isEmpty();
    }

    @Test
    void detect_pngMagicWithCorruptedTail_isUnknown() {
        byte[] bad = PNG.clone();
        bad[7] = 0x0B;
        assertThat(FileTypeSniffer.detect(bad)).isEmpty();
    }

    @Test
    void detect_multipart_readsLeadingBytes() throws IOException {
        MockMultipartFile file = new MockMultipartFile("f", "x.bin", "application/octet-stream", PNG);
        assertThat(FileTypeSniffer.detect(file)).contains(FileTypeSniffer.DetectedType.PNG);
    }

    @Test
    void detect_multipartEmpty_isUnknown() throws IOException {
        MockMultipartFile file = new MockMultipartFile("f", "x.bin", "application/octet-stream", new byte[0]);
        assertThat(FileTypeSniffer.detect(file)).isEqualTo(Optional.empty());
    }

    @Test
    void detect_multipartReadFailure_propagatesIoException() throws IOException {
        org.springframework.web.multipart.MultipartFile file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getInputStream()).thenThrow(new IOException("boom"));
        assertThatThrownBy(() -> FileTypeSniffer.detect(file)).isInstanceOf(IOException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "IMAGE/PNG", " image/png ", "image/png; charset=binary"})
    void matchesDeclared_png_normalisesCaseSpacesAndParameters(String declared) {
        assertThat(FileTypeSniffer.matchesDeclared(declared, FileTypeSniffer.DetectedType.PNG)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/jpg", "image/pjpeg", "Image/JPG"})
    void matchesDeclared_jpegAliases(String declared) {
        assertThat(FileTypeSniffer.matchesDeclared(declared, FileTypeSniffer.DetectedType.JPEG)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "application/octet-stream", "image/png", "text/plain"})
    void matchesDeclared_mismatchOrMissing_isFalse(String declared) {
        assertThat(FileTypeSniffer.matchesDeclared(declared, FileTypeSniffer.DetectedType.PDF)).isFalse();
    }

    @Test
    void matchesDeclared_nullDetected_isFalse() {
        assertThat(FileTypeSniffer.matchesDeclared("image/png", null)).isFalse();
    }

    @Test
    void matchesDeclared_jpegDeclaredPng_isFalse() {
        assertThat(FileTypeSniffer.matchesDeclared("image/png", FileTypeSniffer.DetectedType.JPEG)).isFalse();
    }

    @Test
    void normalizeDeclared_nullAndBlank() {
        assertThat(FileTypeSniffer.normalizeDeclared(null)).isNull();
        assertThat(FileTypeSniffer.normalizeDeclared("  ")).isNull();
        assertThat(FileTypeSniffer.normalizeDeclared(";charset=utf-8")).isNull();
    }
}

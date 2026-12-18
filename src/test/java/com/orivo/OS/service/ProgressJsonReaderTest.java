package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.ProgressValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests for {@link ProgressJsonReader} (US-62).
 *
 * @author Claude Code
 */
class ProgressJsonReaderTest {

    private final ProgressJsonReader reader = new ProgressJsonReader();

    @Test
    void readsUtf8Json() {
        assertThat(reader.read("{\"a\":\"Tiến độ\"}".getBytes(StandardCharsets.UTF_8)).get("a").textValue())
                .isEqualTo("Tiến độ");
    }

    @Test
    void toleratesBom() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        out.writeBytes("{\"schemaVersion\":1}".getBytes(StandardCharsets.UTF_8));

        assertThat(reader.read(out.toByteArray()).get("schemaVersion").intValue()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "{", "not json", "{\"a\":1} {}", "{\"a\":1}x", "{\"a\":1,\"a\":2}"})
    void rejectsInvalidContent(String content) {
        assertInvalid(content.getBytes(StandardCharsets.UTF_8), "The file is not valid JSON");
    }

    @Test
    void rejectsNonUtf8() {
        assertInvalid("{\"a\":\"é\"}".getBytes(StandardCharsets.ISO_8859_1), "UTF-8");
    }

    @Test
    void errorDoesNotEchoContent() {
        ProgressValidationException e = catchThrowableOfType(ProgressValidationException.class,
                () -> reader.read("{\"a\": secretvalue}".getBytes(StandardCharsets.UTF_8)));

        assertThat(e.getErrors().get(0).message()).doesNotContain("secretvalue").contains("line 1");
    }

    private void assertInvalid(byte[] bytes, String message) {
        ProgressValidationException e = catchThrowableOfType(ProgressValidationException.class,
                () -> reader.read(bytes));
        assertThat(e).isNotNull();
        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_PROGRESS_DATA);
        assertThat(e.getErrors()).singleElement().satisfies(error -> {
            assertThat(error.path()).isEqualTo("$");
            assertThat(error.message()).contains(message);
        });
    }
}

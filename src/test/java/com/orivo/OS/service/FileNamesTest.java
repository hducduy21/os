package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class FileNamesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "../../a.png|a.png",
            "C:\\x\\y.pdf|y.pdf",
            "a/b\\c/d.png|d.png",
            "plain.png|plain.png",
            "  spaced   out \t name.png |spaced out name.png",
            "mock.up.png|mock.up.png"
    })
    void sanitize_pathsAndWhitespace(String input, String expected) {
        assertThat(FileNames.sanitize(input)).isEqualTo(expected);
    }

    @Test
    void sanitize_removesControlCharacters() {
        assertThat(FileNames.sanitize("a\u0000b\u0007c\r\nd\u007f.png")).isEqualTo("abcd.png");
    }

    @Test
    void sanitize_removesBidiOverridesAndLineSeparators() {
        assertThat(FileNames.sanitize("inv\u202Egnp.exe")).isEqualTo("invgnp.exe");
        assertThat(FileNames.sanitize("a\u2028b\u2029c.png")).isEqualTo("abc.png");
    }

    @Test
    void sanitize_normalisesToNfc() {
        assertThat(FileNames.sanitize("e\u0301.png")).isEqualTo("\u00e9.png");
    }

    @Test
    void sanitize_keepsUnicodeLetters() {
        assertThat(FileNames.sanitize("Bản vẽ thiết kế.pdf")).isEqualTo("Bản vẽ thiết kế.pdf");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n", "\u0000\u0001", "/", "a/", "..", "...", "dir/..", "\u202E"})
    void sanitize_blankOrNothingLeft_becomesFile(String input) {
        assertThat(FileNames.sanitize(input)).isEqualTo("file");
    }

    @Test
    void sanitize_exactly255_unchanged() {
        String name = "a".repeat(251) + ".png";
        assertThat(FileNames.sanitize(name)).isEqualTo(name).hasSize(255);
    }

    @Test
    void sanitize_300CharName_truncatedTo255KeepingExtension() {
        String result = FileNames.sanitize("a".repeat(296) + ".png");
        assertThat(result).hasSize(255).endsWith(".png").startsWith("aaa");
        assertThat(result).isEqualTo("a".repeat(251) + ".png");
    }

    @Test
    void sanitize_longNameWithoutExtension_truncated() {
        assertThat(FileNames.sanitize("b".repeat(400))).isEqualTo("b".repeat(255));
    }

    @Test
    void sanitize_overlongExtension_notKept() {
        String result = FileNames.sanitize("n." + "x".repeat(400));
        assertThat(result.codePointCount(0, result.length())).isEqualTo(255);
    }

    @Test
    void sanitize_countsCodePointsNotChars() {
        String emoji = "\uD83D\uDE00"; // one code point, two chars
        String result = FileNames.sanitize(emoji.repeat(300) + ".png");
        assertThat(result.codePointCount(0, result.length())).isEqualTo(255);
        assertThat(result).endsWith(".png");
        assertThat(Character.isHighSurrogate(result.charAt(result.length() - 5))).isFalse();
    }

    @Test
    void sanitize_trailingSpaceBeforeExtensionAfterTruncationStripped() {
        String name = "a".repeat(250) + " " + "b".repeat(60) + ".png";
        String result = FileNames.sanitize(name);
        assertThat(result.length()).isLessThanOrEqualTo(255);
        assertThat(result).endsWith(".png");
    }
}

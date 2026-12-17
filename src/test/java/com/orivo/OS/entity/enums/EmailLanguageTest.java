package com.orivo.OS.entity.enums;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link EmailLanguage} (US-50).
 *
 * @author Claude Code
 */
class EmailLanguageTest {

    @Test
    void fromCode_knownCodes_returnLanguage() {
        assertThat(EmailLanguage.fromCode("vi")).contains(EmailLanguage.VI);
        assertThat(EmailLanguage.fromCode("en")).contains(EmailLanguage.EN);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"VI", "EN", "fr", "vi ", "en-US"})
    void fromCode_nullOrUnknown_returnsEmpty(String code) {
        assertThat(EmailLanguage.fromCode(code)).isEmpty();
    }

    @Test
    void codeLocaleAndDefault() {
        assertThat(EmailLanguage.DEFAULT).isEqualTo(EmailLanguage.VI);
        assertThat(EmailLanguage.EN.code()).isEqualTo("en");
        assertThat(EmailLanguage.VI.locale()).isEqualTo(Locale.forLanguageTag("vi"));
        assertThat(EmailLanguage.EN.locale()).isEqualTo(Locale.ENGLISH);
    }
}

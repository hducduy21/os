package com.orivo.OS.entity.converter;

import com.orivo.OS.entity.enums.EmailLanguage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link EmailLanguageConverter} (US-50).
 *
 * @author Claude Code
 */
class EmailLanguageConverterTest {

    private final EmailLanguageConverter converter = new EmailLanguageConverter();

    @ParameterizedTest
    @EnumSource(EmailLanguage.class)
    void knownLanguage_roundTrips(EmailLanguage language) {
        String column = converter.convertToDatabaseColumn(language);

        assertThat(column).isEqualTo(language.code());
        assertThat(converter.convertToEntityAttribute(column)).isEqualTo(language);
    }

    @Test
    void nullAttribute_isWrittenAsDefault() {
        assertThat(converter.convertToDatabaseColumn(null)).isEqualTo("vi");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"fr", "EN"})
    void nullOrUnknownColumn_fallsBackToVietnamese(String value) {
        assertThat(converter.convertToEntityAttribute(value)).isEqualTo(EmailLanguage.VI);
    }
}

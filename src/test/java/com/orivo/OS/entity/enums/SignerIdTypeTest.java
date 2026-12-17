package com.orivo.OS.entity.enums;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link SignerIdType}: titles and ID number rules.
 *
 * @author Claude Code
 */
class SignerIdTypeTest {

    @ParameterizedTest
    @CsvSource({"CCCD,ID number", "PASSPORT,Passport number", "OTHER,Other ID number"})
    void title_perType(SignerIdType type, String title) {
        assertThat(type.title()).isEqualTo(title);
    }

    @ParameterizedTest
    @ValueSource(strings = {"012345678901", "  012345678901  "})
    void cccd_valid(String number) {
        assertThat(SignerIdType.CCCD.isValidNumber(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"01234567890", "0123456789012", "01234567890A", "0123 4567 8901"})
    void cccd_invalid(String number) {
        assertThat(SignerIdType.CCCD.isValidNumber(number)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB1234", "C12345678", " b1234567 "})
    void passport_valid(String number) {
        assertThat(SignerIdType.PASSPORT.isValidNumber(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB123", "AB12345678", "AB-12345", "AB 12345"})
    void passport_invalid(String number) {
        assertThat(SignerIdType.PASSPORT.isValidNumber(number)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "GPLX 79-ABC/01", "12345678901234567890123456789012345678901234567890"})
    void other_valid(String number) {
        assertThat(SignerIdType.OTHER.isValidNumber(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456789012345678901234567890123456789012345678901"})
    void other_overFiftyCharacters_invalid(String number) {
        assertThat(SignerIdType.OTHER.isValidNumber(number)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void blank_invalidForEveryType(SignerIdType type) {
        assertThat(type.isValidNumber("   ")).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void nullOrEmpty_invalid(String number) {
        for (SignerIdType type : SignerIdType.values()) {
            assertThat(type.isValidNumber(number)).isFalse();
        }
    }
}

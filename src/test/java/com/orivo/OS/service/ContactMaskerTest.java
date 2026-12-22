package com.orivo.OS.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ContactMasker} (US-103).
 *
 * @author Claude Code
 */
class ContactMaskerTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "nam@example.com, n***@example.com",
            "a@example.com, a***@example.com",
            "a@b@example.com, a***@example.com",
            "@example.com, ***",
            "not-an-email, ***",
            "NULL, NULL",
            "'  ', NULL"
    })
    void email(String raw, String expected) {
        assertThat(ContactMasker.email(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "0901234567, ***567",
            "+84 90-123.4567, ***567",
            "1234, ***234",
            "123, ***",
            "12, ***",
            "NULL, NULL",
            "'  ', NULL"
    })
    void phone(String raw, String expected) {
        assertThat(ContactMasker.phone(raw)).isEqualTo(expected);
    }
}

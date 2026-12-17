package com.orivo.OS.service;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link EmailNormalizer} (BUG-063).
 *
 * @author Claude Code
 */
class EmailNormalizerTest {

    @Test
    void normalize_null_returnsNull() {
        assertThat(EmailNormalizer.normalize(null)).isNull();
    }

    @Test
    void normalize_trimsAndLowerCases() {
        assertThat(EmailNormalizer.normalize("  Alice@Example.COM \t")).isEqualTo("alice@example.com");
    }

    @Test
    void normalize_alreadyNormalized_unchanged() {
        assertThat(EmailNormalizer.normalize("bob@example.com")).isEqualTo("bob@example.com");
    }

    @Test
    void normalize_blank_returnsEmpty() {
        assertThat(EmailNormalizer.normalize("   ")).isEmpty();
    }

    @Test
    void normalize_usesRootLocale_notTurkishDotlessI() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(EmailNormalizer.normalize("ADMIN@Orivo.IO")).isEqualTo("admin@orivo.io");
        } finally {
            Locale.setDefault(previous);
        }
    }
}

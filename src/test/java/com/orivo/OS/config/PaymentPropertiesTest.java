package com.orivo.OS.config;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Startup constraints and amount limits of {@link PaymentProperties} (US-131).
 *
 * @author Claude Code
 */
class PaymentPropertiesTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void defaults_areValid() {
        assertThat(validator.validate(properties("26000", 1L, 9_999_999_999_999L))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "-,           1,  10",
            "0,           1,  10",
            "-1,          1,  10",
            "1.23456,     1,  10",
            "123456789,   1,  10",
            "26000,       0,  10",
            "26000,       -,  10",
            "26000,       1,  -",
            "26000,       11, 10"
    })
    void invalidValues_areReported(String rate, Long min, Long max) {
        assertThat(validator.validate(properties(rate, min, max))).isNotEmpty();
    }

    @ParameterizedTest
    @CsvSource({"99, false", "100, true", "1000, true", "1001, false"})
    void allows_includesBothLimits(BigDecimal amount, boolean allowed) {
        assertThat(new PaymentProperties.Payos(100L, 1000L).allows(amount)).isEqualTo(allowed);
    }

    private static PaymentProperties properties(String rate, Long min, Long max) {
        return new PaymentProperties(rate == null ? null : new BigDecimal(rate), new BigDecimal("2"),
                new PaymentProperties.Payos(min, max));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-", "0", "-2", "1.234", "1234567"})
    void invalidDefaultPointRate_isReported(String pointRate) {
        PaymentProperties properties = new PaymentProperties(new BigDecimal("26000"),
                pointRate == null ? null : new BigDecimal(pointRate), new PaymentProperties.Payos(1L, 10L));

        assertThat(validator.validate(properties))
                .extracting(v -> v.getPropertyPath().toString()).containsExactly("defaultPointRateUsd")
                .isNotEmpty();
    }
}

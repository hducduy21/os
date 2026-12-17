package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.BudgetCurrency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MoneyFormatter}.
 *
 * @author Claude Code
 */
class MoneyFormatterTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "50000000, VND, 50.000.000",
            "50000000.00, NULL, 50.000.000",
            "500000.5, VND, 500.001",
            "0, VND, 0",
            "-1500000, VND, -1.500.000",
            "2000, USD, '2.000,00'",
            "0.005, USD, '0,01'",
            "1234567.894, USD, '1.234.567,89'",
            "-2000.5, USD, '-2.000,50'",
            "2000, EUR, '2.000,00'"
    })
    void format_perCurrency(BigDecimal amount, BudgetCurrency currency, String expected) {
        assertThat(MoneyFormatter.format(amount, currency)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "1000, VND, 1.000 VND",
            "1000, NULL, 1.000 VND",
            "1000, USD, '1.000,00 USD'",
            "-1000, SGD, '-1.000,00 SGD'"
    })
    void formatWithCode_appendsEffectiveCurrency(BigDecimal amount, BudgetCurrency currency, String expected) {
        assertThat(MoneyFormatter.formatWithCode(amount, currency)).isEqualTo(expected);
    }

    @Test
    void nullAmount_givesEmptyString() {
        assertThat(MoneyFormatter.format(null, BudgetCurrency.USD)).isEmpty();
        assertThat(MoneyFormatter.formatWithCode(null, null)).isEmpty();
    }

    @Test
    void formatWithCodeByLanguage_usesLanguageSeparators() {
        assertThat(MoneyFormatter.formatWithCode(new BigDecimal("50000000"), BudgetCurrency.VND, EmailLanguage.EN))
                .isEqualTo("50,000,000 VND");
        assertThat(MoneyFormatter.formatWithCode(new BigDecimal("2000"), BudgetCurrency.USD, EmailLanguage.VI))
                .isEqualTo("2.000,00 USD");
        assertThat(MoneyFormatter.formatWithCode(new BigDecimal("2000"), null, null)).isEqualTo("2.000 VND");
        assertThat(MoneyFormatter.formatWithCode(null, BudgetCurrency.USD, EmailLanguage.EN)).isEmpty();
    }
}

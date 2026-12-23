package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PaymentConversion} (US-131, SD-epic-15 §2 and §12).
 *
 * @author Claude Code
 */
class PaymentConversionTest {

    private static final BigDecimal RATE = new BigDecimal("26000");

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            // country, invoice currency, amount, rate, method, payment currency, to pay, stored rate
            "VIETNAM, VND, 495,           26000,   PAYOS_QR, VND, 495,              -",
            "VIETNAM, VND, 0.5,           26000,   PAYOS_QR, VND, 1,                -",
            "VIETNAM, VND, 0.49,          26000,   PAYOS_QR, VND, 0,                -",
            "VIETNAM, USD, 19.99,         26000,   PAYOS_QR, VND, 519740,           26000",
            "VIETNAM, USD, 0.01,          25450,   PAYOS_QR, VND, 255,              25450",
            "VIETNAM, USD, 0.01,          25449,   PAYOS_QR, VND, 254,              25449",
            "VIETNAM, USD, 9999999999.99, 26000,   PAYOS_QR, VND, 259999999999740,  26000",
            "GLOBAL,  USD, 19.99,         26000,   SWIFT,    USD, 19.99,            -",
            "GLOBAL,  VND, 130,           26000,   SWIFT,    USD, 0.01,             26000",
            "GLOBAL,  VND, 129,           26000,   SWIFT,    USD, 0.00,             26000",
            "GLOBAL,  VND, 100000,        26000,   SWIFT,    USD, 3.85,             26000",
            "GLOBAL,  VND, 1000000,       25450.5, SWIFT,    USD, 39.29,            25450.5"
    })
    void quote_convertsAndRoundsHalfUpOnce(CustomerCountry country, BudgetCurrency currency, BigDecimal amount,
            BigDecimal rate, String method, BudgetCurrency paymentCurrency, String toPay, BigDecimal storedRate) {
        PaymentQuote quote = PaymentConversion.quote(country, currency, amount, rate).orElseThrow();

        assertThat(quote.method()).isEqualTo(method);
        assertThat(quote.currency()).isEqualTo(paymentCurrency);
        assertThat(quote.amount()).isEqualTo(new BigDecimal(toPay));
        assertThat(quote.exchangeRate()).isEqualTo(storedRate);
    }

    @Test
    void quote_nullCurrency_countsAsVnd() {
        PaymentQuote quote = PaymentConversion.quote(CustomerCountry.VIETNAM, null, BigDecimal.TEN, RATE)
                .orElseThrow();

        assertThat(quote.currency()).isEqualTo(BudgetCurrency.VND);
        assertThat(quote.exchangeRate()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = BudgetCurrency.class, names = {"EUR", "SGD", "AUD"})
    void quote_legacyCurrency_isEmptyForEveryCountry(BudgetCurrency currency) {
        for (CustomerCountry country : CustomerCountry.values()) {
            assertThat(PaymentConversion.quote(country, currency, BigDecimal.TEN, RATE)).isEmpty();
        }
    }

    @Test
    void methodFor_picksSwiftOnlyForGlobal() {
        assertThat(PaymentConversion.methodFor(CustomerCountry.GLOBAL)).isEqualTo(PaymentMethods.SWIFT);
        assertThat(PaymentConversion.methodFor(CustomerCountry.VIETNAM)).isEqualTo(PaymentMethods.PAYOS_QR);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "VND,  2,     26000,     52000",
            "NULL, 2,     26000,     52000",
            "VND,  0.01,  25450.5,   255",
            "USD,  2,     26000,     2.00",
            "USD,  2.005, 26000,     2.01"})
    void fromUsd_givesTheAmountInTheProjectCurrency(BudgetCurrency currency, BigDecimal usd, BigDecimal rate,
                                                    BigDecimal expected) {
        assertThat(PaymentConversion.fromUsd(currency, usd, rate))
                .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo(expected));
    }

    @ParameterizedTest
    @EnumSource(value = BudgetCurrency.class, names = {"EUR", "SGD", "AUD"})
    void fromUsd_legacyCurrency_isEmpty(BudgetCurrency currency) {
        assertThat(PaymentConversion.fromUsd(currency, BigDecimal.ONE, new BigDecimal("26000"))).isEmpty();
    }
}

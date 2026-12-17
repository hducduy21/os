package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link ChangeRequestPriceRules} (US-26).
 *
 * @author Claude Code
 */
class ChangeRequestPriceRulesTest {

    @ParameterizedTest(name = "{2} {0}/{1} -> {3}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, 0, USD, PRICE_NOT_POSITIVE",
            "0, 0, USD, PRICE_NOT_POSITIVE",
            "-1, NULL, USD, PRICE_NOT_POSITIVE",
            "0.004, NULL, USD, PRICE_NOT_POSITIVE",
            "9999999999.995, NULL, USD, PRICE_OUT_OF_RANGE",
            "10000000000, NULL, VND, PRICE_OUT_OF_RANGE",
            "100.5, NULL, VND, PRICE_DECIMALS_NOT_ALLOWED",
            "100, 0.5, VND, PRICE_DECIMALS_NOT_ALLOWED",
            "100.5, NULL, NULL, PRICE_DECIMALS_NOT_ALLOWED",
            "100, -1, USD, INVALID_DEPOSIT",
            "100, 100.01, USD, INVALID_DEPOSIT"
    })
    void validate_rejects(BigDecimal price, BigDecimal deposit, BudgetCurrency currency, ErrorCode expected) {
        assertThatThrownBy(() -> ChangeRequestPriceRules.validate(price, deposit, currency))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{2} {0}/{1}")
    @CsvSource(nullValues = "NULL", value = {
            "100, NULL, VND, 100.00, 0.00",
            "100, 100, VND, 100.00, 100.00",
            "100.00, 0, VND, 100.00, 0.00",
            "0.005, NULL, USD, 0.01, 0.00",
            "10.125, 10.125, USD, 10.13, 10.13",
            "9999999999.99, 1, USD, 9999999999.99, 1.00"
    })
    void validate_roundsHalfUpAndDefaultsDeposit(BigDecimal price, BigDecimal deposit, BudgetCurrency currency,
                                                 BigDecimal expectedPrice, BigDecimal expectedDeposit) {
        ChangeRequestPriceRules.Terms terms = ChangeRequestPriceRules.validate(price, deposit, currency);

        assertThat(terms.price()).isEqualTo(expectedPrice);
        assertThat(terms.deposit()).isEqualTo(expectedDeposit);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 100.00, 10.00, true",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 100, 10, true",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 101, 10, false",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, 100, 11, false",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, NULL, 10, false",
            "CONFIRM_PRICE_RE_ESTIMATE, 100, 10, false",
            "CONFIRM_PRICE_ESTIMATING, 100, 10, false"
    })
    void isUnchangedReSend(ProjectStep step, BigDecimal price, BigDecimal deposit, boolean expected) {
        ChangeRequestPriceRules.Terms terms =
                new ChangeRequestPriceRules.Terms(new BigDecimal("100.00"), new BigDecimal("10.00"));

        assertThat(ChangeRequestPriceRules.isUnchangedReSend(step, price, deposit, terms)).isEqualTo(expected);
    }

    @Test
    void isUnchangedReSend_nullStoredDepositCountsAsZero() {
        assertThat(ChangeRequestPriceRules.isUnchangedReSend(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION,
                BigDecimal.TEN, null, new ChangeRequestPriceRules.Terms(BigDecimal.TEN, BigDecimal.ZERO))).isTrue();
    }

    @Test
    void sameAmount_nullEqualsOnlyNull() {
        assertThat(ChangeRequestPriceRules.sameAmount(null, null)).isTrue();
        assertThat(ChangeRequestPriceRules.sameAmount(BigDecimal.ZERO, null)).isFalse();
        assertThat(ChangeRequestPriceRules.sameAmount(new BigDecimal("1.001"), BigDecimal.ONE)).isTrue();
    }
}

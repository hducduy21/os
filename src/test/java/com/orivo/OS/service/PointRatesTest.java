package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PointRateChangedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link PointRates} (US-137).
 *
 * @author Claude Code
 */
class PointRatesTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "52000,     VND",
            "52000.00,  VND",
            "52000,     NULL",
            "2,         USD",
            "0.01,      USD",
            "2.500,     USD",
            "999999.99, USD"})
    void validate_returnsTheRateAtStoredScale(String rate, BudgetCurrency currency) {
        BigDecimal result = PointRates.validate(new BigDecimal(rate), currency);

        assertThat(result).isEqualByComparingTo(rate);
        assertThat(result.scale()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL,       USD, PRICE_NOT_POSITIVE",
            "0,          USD, PRICE_NOT_POSITIVE",
            "-1,         USD, PRICE_NOT_POSITIVE",
            "1000000,    USD, PRICE_OUT_OF_RANGE",
            "999999.999, USD, PRICE_OUT_OF_RANGE",
            "2.005,      USD, PRICE_DECIMALS_NOT_ALLOWED",
            "52000.5,    VND, PRICE_DECIMALS_NOT_ALLOWED",
            "52000.5,    NULL, PRICE_DECIMALS_NOT_ALLOWED"})
    void validate_refusesWithPriceCodes(String rate, BudgetCurrency currency, ErrorCode expected) {
        assertThatThrownBy(() -> PointRates.validate(rate == null ? null : new BigDecimal(rate), currency))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @Test
    void requireCurrent_sameValueAtAnotherScalePasses() {
        assertThatCode(() -> PointRates.requireCurrent(project("2.50"), new BigDecimal("2.5")))
                .doesNotThrowAnyException();
    }

    @Test
    void requireCurrent_missingRate_isAFieldError() {
        assertThatThrownBy(() -> PointRates.requireCurrent(project("2.50"), null))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getFieldErrors()).containsKey("pointRate"));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"2.50", "NULL"})
    void requireCurrent_differentOrNoStoredRate_carriesTheCurrentOne(String stored) {
        assertThatThrownBy(() -> PointRates.requireCurrent(project(stored), new BigDecimal("3")))
                .isInstanceOfSatisfying(PointRateChangedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.POINT_RATE_CHANGED);
                    assertThat(e.getCurrent().pointRate())
                            .isEqualTo(stored == null ? null : new BigDecimal(stored));
                    assertThat(e.getCurrent().currency()).isEqualTo(BudgetCurrency.USD);
                });
    }

    private static Project project(String rate) {
        return Project.builder().budgetCurrency(BudgetCurrency.USD)
                .pointRate(rate == null ? null : new BigDecimal(rate)).build();
    }
}

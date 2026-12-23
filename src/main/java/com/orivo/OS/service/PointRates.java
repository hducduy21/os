package com.orivo.OS.service;

import com.orivo.OS.dto.response.PointRateChangedData;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.PointRateChangedException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rules of the rate per story point of a continuous project (US-137, SD-epic-17 §2). Pure, no dependencies.
 *
 * @author Claude Code
 */
public final class PointRates {

    /** Largest rate: an invoice of 10,000 points still fits {@code invoices.amount DECIMAL(12,2)}. */
    public static final BigDecimal MAX_RATE = new BigDecimal("999999.99");

    private static final int STORED_SCALE = 2;
    private static final String FIELD = "pointRate";

    private PointRates() {
    }

    /**
     * Checks a rate sent by an admin. Too many decimals are refused, never rounded.
     *
     * @param rate     the raw request value; may be null
     * @param currency the project currency; null counts as VND
     * @return the rate at the stored scale
     * @throws AppException {@code PRICE_NOT_POSITIVE}, {@code PRICE_OUT_OF_RANGE} or {@code PRICE_DECIMALS_NOT_ALLOWED}
     */
    public static BigDecimal validate(BigDecimal rate, BudgetCurrency currency) {
        if (rate == null || rate.signum() <= 0) {
            throw new AppException(ErrorCode.PRICE_NOT_POSITIVE,
                    "The rate per point is required and must be greater than 0");
        }
        if (rate.compareTo(MAX_RATE) > 0) {
            throw new AppException(ErrorCode.PRICE_OUT_OF_RANGE, "The rate per point must not exceed " + MAX_RATE);
        }
        int decimals = ProjectMoney.scaleOf(currency);
        if (rate.stripTrailingZeros().scale() > decimals) {
            throw new AppException(ErrorCode.PRICE_DECIMALS_NOT_ALLOWED, decimals == 0
                    ? "A VND rate per point must be a whole number"
                    : "The rate per point must have at most " + decimals + " decimals");
        }
        return rate.setScale(STORED_SCALE, RoundingMode.UNNECESSARY);
    }

    /**
     * Requires that the customer confirms the rate that is stored now (stale page guard).
     *
     * @param project   the locked project
     * @param confirmed the rate the customer saw; may be null
     * @throws FieldValidationException  {@code VALIDATION_ERROR} on {@code pointRate} when it was not sent
     * @throws PointRateChangedException {@code POINT_RATE_CHANGED} with the current rate when it differs
     */
    public static void requireCurrent(Project project, BigDecimal confirmed) {
        if (confirmed == null) {
            throw new FieldValidationException(FIELD, "is required");
        }
        if (project.getPointRate() == null || project.getPointRate().compareTo(confirmed) != 0) {
            throw new PointRateChangedException(
                    new PointRateChangedData(project.getPointRate(), ProjectMoney.currencyOf(project)));
        }
    }
}

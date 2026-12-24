package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;

/**
 * {@code data} of the 409 {@code POINT_RATE_CHANGED} error (US-137): the current rate, so the client can show it.
 *
 * @param pointRate the current rate per story point
 * @param currency  the project currency
 * @author Claude Code
 */
public record PointRateChangedData(BigDecimal pointRate, BudgetCurrency currency) {
}

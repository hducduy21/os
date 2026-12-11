package com.fis.OS.service;

import com.fis.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Formats money amounts for server-generated text (notifications, activity, contract data) in the project
 * currency (US-32, SD-epic-3 §8): VND -> {@code 50.000.000} (grouping {@code .}, no decimals, HALF_UP);
 * USD and legacy currencies -> {@code 2.000,00} (grouping {@code .}, decimal {@code ,}, 2 decimals, HALF_UP).
 * A null currency counts as VND. Never used by the front end; no conversion is applied.
 *
 * @author Claude Code
 */
public final class MoneyFormatter {

    private static final String WHOLE_PATTERN = "#,##0";
    private static final String TWO_DECIMALS_PATTERN = "#,##0.00";

    private MoneyFormatter() {
    }

    /**
     * Formats {@code amount} in the given currency, without the currency code.
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @return the formatted amount, e.g. {@code 50.000.000} (VND) or {@code 2.000,00} (USD)
     */
    public static String format(BigDecimal amount, BudgetCurrency currency) {
        if (amount == null) {
            return "";
        }
        boolean whole = ProjectMoney.orDefault(currency) == BudgetCurrency.VND;
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        symbols.setMinusSign('-');
        // DecimalFormat is not thread-safe: build one per call
        DecimalFormat format = new DecimalFormat(whole ? WHOLE_PATTERN : TWO_DECIMALS_PATTERN, symbols);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(amount.setScale(ProjectMoney.scaleOf(currency), RoundingMode.HALF_UP));
    }

    /**
     * Formats {@code amount} followed by the currency code, e.g. {@code 50.000.000 VND} or {@code 2.000,00 USD}.
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @return the formatted amount with its currency code
     */
    public static String formatWithCode(BigDecimal amount, BudgetCurrency currency) {
        if (amount == null) {
            return "";
        }
        return format(amount, currency) + " " + ProjectMoney.orDefault(currency).name();
    }
}

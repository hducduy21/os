package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;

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
    /** An exchange rate has at most 4 decimals ({@code app.payment.usd-vnd-rate}). */
    private static final String RATE_PATTERN = "#,##0.####";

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
        return format(amount, currency, EmailLanguage.VI);
    }

    /**
     * Formats {@code amount} without the currency code in the separators of a language: {@code vi} ->
     * {@code 50.000.000} / {@code 2.000,00}; {@code en} -> {@code 50,000,000} / {@code 2,000.00} (US-135).
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @param language the language; null counts as {@link EmailLanguage#DEFAULT}
     * @return the formatted amount
     */
    public static String format(BigDecimal amount, BudgetCurrency currency, EmailLanguage language) {
        if (amount == null) {
            return "";
        }
        boolean whole = ProjectMoney.orDefault(currency) == BudgetCurrency.VND;
        return decimalFormat(whole ? WHOLE_PATTERN : TWO_DECIMALS_PATTERN, language)
                .format(amount.setScale(ProjectMoney.scaleOf(currency), RoundingMode.HALF_UP));
    }

    /**
     * Formats an exchange rate exactly as configured, without padding decimals: {@code 26.000} (vi),
     * {@code 26,000} (en).
     *
     * @param rate     VND per 1 USD, not null
     * @param language the language; null counts as {@link EmailLanguage#DEFAULT}
     * @return the formatted rate
     */
    public static String formatRate(BigDecimal rate, EmailLanguage language) {
        return decimalFormat(RATE_PATTERN, language).format(rate);
    }

    /**
     * Formats {@code amount} with its currency code in the style of a notification language (epic-5, SD §7; US-129):
     * {@code vi} -> code last, {@code 50.000.000 VND} / {@code 2.000,00 USD}; {@code en} -> code first,
     * {@code VND 50,000,000} / {@code USD 2,000.00}. Scale and rounding as {@link #format(BigDecimal, BudgetCurrency)}.
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @param language the notification language; null counts as {@link EmailLanguage#DEFAULT}
     * @return the formatted amount with its currency code
     */
    public static String formatWithCode(BigDecimal amount, BudgetCurrency currency, EmailLanguage language) {
        if (amount == null) {
            return "";
        }
        String number = format(amount, currency, language);
        String code = ProjectMoney.orDefault(currency).name();
        return language == EmailLanguage.EN ? code + " " + number : number + " " + code;
    }

    private static DecimalFormat decimalFormat(String pattern, EmailLanguage language) {
        boolean english = language == EmailLanguage.EN;
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator(english ? ',' : '.');
        symbols.setDecimalSeparator(english ? '.' : ',');
        symbols.setMinusSign('-');
        // DecimalFormat is not thread-safe: build one per call
        DecimalFormat format = new DecimalFormat(pattern, symbols);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format;
    }

    /**
     * Formats {@code amount} followed by the currency code, e.g. {@code 50.000.000 VND} or {@code 2.000,00 USD}.
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @return the formatted amount with its currency code
     */
    public static String formatWithCode(BigDecimal amount, BudgetCurrency currency) {
        return formatWithCode(amount, currency, EmailLanguage.VI);
    }
}

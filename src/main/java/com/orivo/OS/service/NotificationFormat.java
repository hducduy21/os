package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Formatting rules of notification text (SD-epic-5 §3, §7): money in the project currency per language (never
 * {@code $}), business dates per language, truncation to the column sizes (code points, surrogate-safe).
 * Pure static, no Spring.
 *
 * @author Claude Code
 */
public final class NotificationFormat {

    /** {@code notifications.title} is VARCHAR(255). */
    public static final int TITLE_MAX = 255;
    /** {@code notifications.body} is VARCHAR(1000). */
    public static final int BODY_MAX = 1000;
    /** {@code notifications.project_name} / {@code customer_name} are VARCHAR(255). */
    public static final int NAME_MAX = 255;
    /** {@code notifications.project_code} is VARCHAR(50). */
    public static final int CODE_MAX = 50;

    private static final DateTimeFormatter VI_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);
    private static final DateTimeFormatter EN_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final String ELLIPSIS = "…";

    private NotificationFormat() {
    }

    /**
     * Formats a plain-decimal amount param with its currency code in the given language.
     *
     * @param amount          the param value (e.g. {@code 50000000.00}); null/blank gives an empty string
     * @param currency        the currency param ({@code VND|USD|…}); null or unknown uses {@code fallbackCurrency}
     * @param fallbackCurrency the project currency; null counts as VND
     * @param language        the language
     * @return e.g. {@code 50.000.000 VND} (vi) / {@code 50,000,000 VND} (en); an unparsable amount is returned as is
     */
    public static String money(String amount, String currency, BudgetCurrency fallbackCurrency,
                               EmailLanguage language) {
        if (amount == null || amount.isBlank()) {
            return "";
        }
        BudgetCurrency effective = parseCurrency(currency, fallbackCurrency);
        try {
            return MoneyFormatter.formatWithCode(new BigDecimal(amount.trim()), effective, language);
        } catch (NumberFormatException e) {
            return amount;
        }
    }

    /**
     * Formats a {@code YYYY-MM-DD} business-date param: {@code dd/MM/yyyy} (vi) or {@code d MMM yyyy} (en).
     *
     * @param isoDate  the param value; null gives an empty string
     * @param language the language
     * @return the formatted date; an unparsable value is returned as is
     */
    public static String date(String isoDate, EmailLanguage language) {
        if (isoDate == null || isoDate.isBlank()) {
            return "";
        }
        try {
            LocalDate date = LocalDate.parse(isoDate.trim());
            return (language == EmailLanguage.EN ? EN_DATE : VI_DATE).format(date);
        } catch (DateTimeParseException e) {
            return isoDate;
        }
    }

    /**
     * Cuts a text to at most {@code max} code points, ending with {@code …} when cut; never splits a surrogate pair.
     *
     * @param text the text; null stays null
     * @param max  the maximum number of code points (>= 1)
     * @return the text, possibly cut
     */
    public static String truncate(String text, int max) {
        if (text == null || text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        int end = text.offsetByCodePoints(0, max - 1);
        return text.substring(0, end) + ELLIPSIS;
    }

    private static BudgetCurrency parseCurrency(String currency, BudgetCurrency fallback) {
        if (currency != null) {
            try {
                return BudgetCurrency.valueOf(currency.trim());
            } catch (IllegalArgumentException e) {
                // unknown code: fall back to the project currency
            }
        }
        return ProjectMoney.orDefault(fallback);
    }
}

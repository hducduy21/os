package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectCurrency;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Currency and money rules of a project (US-32, SD-epic-3 §8). The project currency is
 * {@code projects.budget_currency}; null counts as VND. Amounts are never converted between currencies.
 *
 * @author Claude Code
 */
public final class ProjectMoney {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private ProjectMoney() {
    }

    /**
     * Returns {@code currency}, or VND when it is null (legacy rows).
     *
     * @param currency the stored currency; may be null
     * @return the effective currency, never null
     */
    public static BudgetCurrency orDefault(BudgetCurrency currency) {
        return currency != null ? currency : BudgetCurrency.VND;
    }

    /**
     * Returns the effective currency of a project (null stored value -> VND).
     *
     * @param project the project
     * @return the project currency, never null
     */
    public static BudgetCurrency currencyOf(Project project) {
        return orDefault(project.getBudgetCurrency());
    }

    /**
     * Parses the currency sent when a project or lead is created: null (absent) -> empty, and the caller applies the
     * default of the country (US-127); exactly {@code VND} or {@code USD} (exact, case-sensitive, no surrounding
     * whitespace) -> that currency; anything else, including EUR/SGD/AUD, padded ({@code " VND "}, BUG-026),
     * lowercase, blank and unknown values -> {@code UNSUPPORTED_CURRENCY}.
     *
     * @param raw the request value; may be null
     * @return the requested currency, or empty when none was sent
     * @throws AppException {@code UNSUPPORTED_CURRENCY} for any value other than VND/USD
     */
    public static Optional<ProjectCurrency> parseCreateCurrency(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        for (ProjectCurrency currency : ProjectCurrency.values()) {
            if (currency.name().equals(raw)) {
                return Optional.of(currency);
            }
        }
        throw new AppException(ErrorCode.UNSUPPORTED_CURRENCY);
    }

    /**
     * Rejects an attempt to change the project currency: a non-null request value must equal the stored
     * currency (null stored = VND), compared exactly like on create (BUG-026: no trimming, case-sensitive).
     * Unknown or padded values never equal the stored one and are rejected as well.
     *
     * @param project   the project being updated
     * @param requested the request value; null/absent means no change and is accepted
     * @throws AppException {@code CURRENCY_NOT_CHANGEABLE} when the value differs from the stored currency
     */
    public static void requireUnchangedCurrency(Project project, String requested) {
        if (requested == null) {
            return;
        }
        if (!currencyOf(project).name().equals(requested)) {
            throw new AppException(ErrorCode.CURRENCY_NOT_CHANGEABLE);
        }
    }

    /**
     * Rejects a VND price with a non-zero fractional part (whole VND only). USD (and legacy currencies) may
     * carry decimals. Checked on the raw value, before any rounding.
     *
     * @param price    the requested price, not null
     * @param currency the project currency; null counts as VND
     * @throws AppException {@code PRICE_DECIMALS_NOT_ALLOWED} for a VND price with decimals
     */
    public static void requireAllowedDecimals(BigDecimal price, BudgetCurrency currency) {
        if (orDefault(currency) == BudgetCurrency.VND && hasFraction(price)) {
            throw new AppException(ErrorCode.PRICE_DECIMALS_NOT_ALLOWED);
        }
    }

    /**
     * Deposit (50%) of a price: VND -> price/2 rounded HALF_UP to a whole amount; USD and legacy currencies
     * -> rounded HALF_UP to 2 decimals.
     *
     * @param price    the confirmed price, not null
     * @param currency the project currency; null counts as VND
     * @return the deposit amount
     */
    public static BigDecimal depositOf(BigDecimal price, BudgetCurrency currency) {
        return price.divide(TWO, scaleOf(currency), RoundingMode.HALF_UP);
    }

    /**
     * Balance after the deposit: {@code price - depositOf(price, currency)}, so deposit and balance always
     * add up to the price (both whole for VND).
     *
     * @param price    the confirmed price, not null
     * @param currency the project currency; null counts as VND
     * @return the balance amount
     */
    public static BigDecimal balanceOf(BigDecimal price, BudgetCurrency currency) {
        return price.subtract(depositOf(price, currency));
    }

    /**
     * Number of decimals of amounts in the given currency: 0 for VND, 2 otherwise.
     *
     * @param currency the currency; null counts as VND
     * @return the scale
     */
    public static int scaleOf(BudgetCurrency currency) {
        return orDefault(currency) == BudgetCurrency.VND ? 0 : 2;
    }

    private static boolean hasFraction(BigDecimal value) {
        return value.signum() != 0 && value.stripTrailingZeros().scale() > 0;
    }
}

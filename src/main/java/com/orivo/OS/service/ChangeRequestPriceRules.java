package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Price and deposit rules of a Change Request (US-26, SD-epic-4-change-request §3.1, §3.2, §9). Pure static, no
 * Spring, nothing loaded or stored. Amounts are compared after rounding HALF_UP to the column scale (2).
 *
 * @author Claude Code
 */
public final class ChangeRequestPriceRules {

    /** Largest value of {@code change_requests.price DECIMAL(12,2)}. */
    public static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");

    private static final int SCALE = 2;

    private ChangeRequestPriceRules() {
    }

    /**
     * Validated price and deposit, both at scale 2.
     *
     * @param price   the price (> 0)
     * @param deposit the deposit (0 <= deposit <= price)
     */
    public record Terms(BigDecimal price, BigDecimal deposit) {
    }

    /**
     * Validates the price and deposit sent by an admin, in this order: price null -> {@code PRICE_NOT_POSITIVE};
     * VND price or deposit with a fractional part (raw value) -> {@code PRICE_DECIMALS_NOT_ALLOWED}; rounded price
     * <= 0 -> {@code PRICE_NOT_POSITIVE}; > {@link #MAX_PRICE} -> {@code PRICE_OUT_OF_RANGE}; deposit (null -> 0)
     * rounded < 0 or > the rounded price -> {@code INVALID_DEPOSIT}.
     *
     * @param price    the raw price
     * @param deposit  the raw deposit, null means 0
     * @param currency the CR currency; null counts as VND
     * @return the rounded terms
     * @throws AppException on the first broken rule
     */
    public static Terms validate(BigDecimal price, BigDecimal deposit, BudgetCurrency currency) {
        if (price == null) {
            throw new AppException(ErrorCode.PRICE_NOT_POSITIVE);
        }
        BigDecimal rawDeposit = deposit == null ? BigDecimal.ZERO : deposit;
        ProjectMoney.requireAllowedDecimals(price, currency);
        ProjectMoney.requireAllowedDecimals(rawDeposit, currency);
        BigDecimal roundedPrice = round(price);
        if (roundedPrice.signum() <= 0) {
            throw new AppException(ErrorCode.PRICE_NOT_POSITIVE);
        }
        if (roundedPrice.compareTo(MAX_PRICE) > 0) {
            throw new AppException(ErrorCode.PRICE_OUT_OF_RANGE);
        }
        BigDecimal roundedDeposit = round(rawDeposit);
        if (roundedDeposit.signum() < 0 || roundedDeposit.compareTo(roundedPrice) > 0) {
            throw new AppException(ErrorCode.INVALID_DEPOSIT);
        }
        return new Terms(roundedPrice, roundedDeposit);
    }

    /**
     * Whether a price send repeats the terms the owner is already looking at (SD §3.1): the CR was already
     * {@code CONFIRM_PRICE_WAITING_CONFIRMATION} and price and deposit are unchanged. No notification and no
     * activity are produced then.
     *
     * @param previousStep    the step before this send
     * @param previousPrice   the stored price before this send; null when never priced
     * @param previousDeposit the stored deposit before this send; null counts as 0
     * @param terms           the new validated terms
     * @return true for an unchanged re-send while waiting
     */
    public static boolean isUnchangedReSend(ProjectStep previousStep, BigDecimal previousPrice,
                                            BigDecimal previousDeposit, Terms terms) {
        return previousStep == ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION
                && sameAmount(previousPrice, terms.price())
                && sameAmount(previousDeposit == null ? BigDecimal.ZERO : previousDeposit, terms.deposit());
    }

    /**
     * Whether two amounts are equal after rounding HALF_UP to scale 2; null equals only null.
     *
     * @param a the first amount
     * @param b the second amount
     * @return true when both are null or equal by value
     */
    public static boolean sameAmount(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == null && b == null;
        }
        return round(a).compareTo(round(b)) == 0;
    }

    private static BigDecimal round(BigDecimal value) {
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }
}

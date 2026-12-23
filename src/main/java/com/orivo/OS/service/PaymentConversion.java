package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Payment method and amount of an invoice (US-131, SD-epic-15 §2): customers of VIETNAM projects pay VND by PayOS,
 * customers of GLOBAL projects pay USD by SWIFT. The only place that converts between currencies; every result is
 * rounded once, HALF_UP. Limits are not checked here.
 *
 * @author Claude Code
 */
public final class PaymentConversion {

    private static final int USD_SCALE = 2;

    private PaymentConversion() {
    }

    /**
     * Returns the online payment method of a project.
     *
     * @param country the project country
     * @return {@link PaymentMethods#SWIFT} for GLOBAL, otherwise {@link PaymentMethods#PAYOS_QR}
     */
    public static String methodFor(CustomerCountry country) {
        return country == CustomerCountry.GLOBAL ? PaymentMethods.SWIFT : PaymentMethods.PAYOS_QR;
    }

    /**
     * Calculates what the customer has to pay.
     *
     * @param country  the project country
     * @param currency the invoice currency, null counts as VND
     * @param amount   the invoice amount, not null
     * @param rate     VND per 1 USD, positive
     * @return the quote, or empty for a legacy currency (EUR, SGD, AUD) that cannot be paid online
     */
    public static Optional<PaymentQuote> quote(CustomerCountry country, BudgetCurrency currency, BigDecimal amount,
                                               BigDecimal rate) {
        BudgetCurrency invoiceCurrency = ProjectMoney.orDefault(currency);
        if (invoiceCurrency != BudgetCurrency.VND && invoiceCurrency != BudgetCurrency.USD) {
            return Optional.empty();
        }
        String method = methodFor(country);
        boolean paidInVnd = PaymentMethods.PAYOS_QR.equals(method);
        BudgetCurrency paymentCurrency = paidInVnd ? BudgetCurrency.VND : BudgetCurrency.USD;
        boolean converted = invoiceCurrency != paymentCurrency;
        BigDecimal toPay;
        if (paidInVnd) {
            toPay = wholeVnd(converted ? amount.multiply(rate) : amount);
        } else {
            toPay = converted
                    ? amount.divide(rate, USD_SCALE, RoundingMode.HALF_UP)
                    : amount.setScale(USD_SCALE, RoundingMode.HALF_UP);
        }
        return Optional.of(new PaymentQuote(method, paymentCurrency, toPay, converted ? rate : null));
    }

    /**
     * Converts a USD setting into a project currency.
     *
     * @param currency the target currency, null counts as VND
     * @param usd      the USD amount, not null
     * @param rate     VND per 1 USD, positive
     * @return whole VND or USD with 2 decimals; empty for a legacy currency (EUR, SGD, AUD)
     */
    public static Optional<BigDecimal> fromUsd(BudgetCurrency currency, BigDecimal usd, BigDecimal rate) {
        return switch (ProjectMoney.orDefault(currency)) {
            case VND -> Optional.of(wholeVnd(usd.multiply(rate)));
            case USD -> Optional.of(usd.setScale(USD_SCALE, RoundingMode.HALF_UP));
            default -> Optional.empty();
        };
    }

    /**
     * Rounds a VND amount to whole VND.
     *
     * @param amount the amount, not null
     * @return the amount without decimals, HALF_UP
     */
    public static BigDecimal wholeVnd(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP);
    }
}

package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;

/**
 * What a customer has to pay for an invoice (US-131), see {@link PaymentConversion}.
 *
 * @param method       a {@link PaymentMethods} value
 * @param currency     the payment currency
 * @param amount       the amount to pay: whole VND, or USD with 2 decimals
 * @param exchangeRate VND per USD, null when nothing is converted
 * @author Claude Code
 */
public record PaymentQuote(String method, BudgetCurrency currency, BigDecimal amount, BigDecimal exchangeRate) {
}

package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;

/**
 * How an invoice is or was paid (US-131, SD-epic-15 §7). Clients show it and never calculate.
 *
 * @param method       {@code PAYOS_QR}, {@code SWIFT} or {@code MANUAL}
 * @param currency     the payment currency
 * @param amount       the amount in that currency
 * @param exchangeRate VND per USD, null when nothing is converted
 * @param fixed        true for stored values, false for a quote at the current rate
 * @author Claude Code
 */
public record InvoiceSettlement(
        String method,
        BudgetCurrency currency,
        BigDecimal amount,
        BigDecimal exchangeRate,
        boolean fixed) {
}

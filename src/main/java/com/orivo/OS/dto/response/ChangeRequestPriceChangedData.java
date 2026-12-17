package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;

/**
 * {@code data} of the 409 {@code PRICE_CHANGED} error (US-26, SD-epic-4-change-request §3.2): the CR's current
 * price, deposit and currency, so the client can show the new terms.
 *
 * @param price    the current CR price
 * @param deposit  the current CR deposit
 * @param currency the CR currency
 * @author Claude Code
 */
public record ChangeRequestPriceChangedData(BigDecimal price, BigDecimal deposit, BudgetCurrency currency) {
}

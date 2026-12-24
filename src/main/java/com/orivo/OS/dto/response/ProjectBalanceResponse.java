package com.orivo.OS.dto.response;

import java.math.BigDecimal;

/**
 * Final balance of the project for admins (US-122, SD-epic-13 §6).
 *
 * @param amount price minus the project deposit invoice, in the project currency; null without a price; may be 0 or
 *               less, then there is nothing to bill
 * @param issued whether the project's balance invoice exists
 * @author Claude Code
 */
public record ProjectBalanceResponse(BigDecimal amount, boolean issued) {
}

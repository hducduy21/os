package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * A customer's invoice totals for one currency (US-32); the invoice currency is its project's currency.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceCurrencyTotalsResponse {

    /** Sum of the paid invoices in this currency. */
    private BigDecimal totalPaid;

    /** Sum of the not-yet-paid invoices in this currency. */
    private BigDecimal upcomingAmount;
}

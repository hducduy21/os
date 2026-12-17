package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Aggregated invoice statistics for a customer's dashboard.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceStatsResponse {

    /** Deprecated (US-32): sum of paid VND invoices only; use {@code byCurrency}. */
    private BigDecimal totalPaid;

    /** Deprecated (US-32): sum of not-yet-paid VND invoices only; use {@code byCurrency}. */
    private BigDecimal upcomingAmount;

    /**
     * Amount totals per invoice (project) currency (US-32): keys only for currencies present, a null
     * project currency counts as VND; never summed across currencies.
     */
    private Map<BudgetCurrency, InvoiceCurrencyTotalsResponse> byCurrency;

    /** Total number of invoices across all statuses. */
    private int totalInvoices;

    /** Number of invoices that are not yet paid. */
    private int upcomingCount;
}

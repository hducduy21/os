package com.fis.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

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

    /** Total amount paid across all paid invoices. */
    private BigDecimal totalPaid;

    /** Total amount of upcoming (pending/overdue) invoices. */
    private BigDecimal upcomingAmount;

    /** Total number of invoices across all statuses. */
    private int totalInvoices;

    /** Number of invoices that are not yet paid. */
    private int upcomingCount;
}

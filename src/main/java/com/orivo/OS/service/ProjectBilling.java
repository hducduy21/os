package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectBillingResponse;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Billing summary of a continuous project from its period invoices (US-140, SD-epic-17 §6). Pure, no dependencies.
 *
 * @author Claude Code
 */
public final class ProjectBilling {

    private static final int STORED_SCALE = 2;

    private ProjectBilling() {
    }

    /**
     * Maps the sums of the grouped list query, with the same rules as {@link #of}.
     *
     * @param totals the sums; null for a project without counted invoices
     * @return the summary; all zero for null
     */
    public static ProjectBillingResponse ofTotals(PeriodInvoiceTotals totals) {
        if (totals == null) {
            return of(List.of());
        }
        BigDecimal billed = totals.billed().setScale(STORED_SCALE, RoundingMode.HALF_UP);
        BigDecimal paid = totals.paid().setScale(STORED_SCALE, RoundingMode.HALF_UP);
        return new ProjectBillingResponse(totals.invoiceCount().intValue(),
                totals.storyPoints() == null ? 0 : totals.storyPoints(), billed, paid, billed.subtract(paid));
    }

    /**
     * Sums the period invoices that are not cancelled. A voided invoice that was paid late is PAID, so it counts as
     * billed and paid.
     *
     * @param invoices the project's invoices; other kinds are ignored
     * @return the summary; all zero without invoices
     */
    public static ProjectBillingResponse of(List<Invoice> invoices) {
        int count = 0;
        long points = 0;
        BigDecimal billed = BigDecimal.ZERO.setScale(STORED_SCALE, RoundingMode.UNNECESSARY);
        BigDecimal paid = billed;
        for (Invoice invoice : invoices) {
            if (invoice.getKind() != InvoiceKind.PERIOD || invoice.getStatus() == InvoiceStatus.CANCELLED) {
                continue;
            }
            count++;
            points += invoice.getStoryPoints() == null ? 0 : invoice.getStoryPoints();
            billed = billed.add(invoice.getAmount());
            if (invoice.getStatus() == InvoiceStatus.PAID) {
                paid = paid.add(invoice.getAmount());
            }
        }
        return new ProjectBillingResponse(count, points, billed, paid, billed.subtract(paid));
    }
}

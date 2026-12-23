package com.orivo.OS.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code data} of the 409 {@code PERIOD_OVERLAP} error (US-140): the invoices the new period overlaps, oldest first.
 *
 * @param invoices the overlapping period invoices that are not cancelled
 * @author Claude Code
 */
public record PeriodOverlapData(List<OverlappingInvoice> invoices) {

    /**
     * One overlapping invoice.
     *
     * @param invoiceNumber the invoice number
     * @param periodStart   first day of its period
     * @param periodEnd     last day of its period
     * @author Claude Code
     */
    public record OverlappingInvoice(String invoiceNumber, LocalDate periodStart, LocalDate periodEnd) {
    }
}

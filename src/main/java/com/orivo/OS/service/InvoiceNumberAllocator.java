package com.orivo.OS.service;

/**
 * Allocates unique invoice numbers {@code INV-{year}-{NNNN}} (BUG-020). The single entry point for invoice
 * numbering: never derive a number from a row count.
 *
 * @author Claude Code
 */
public interface InvoiceNumberAllocator {

    /**
     * Allocates the next invoice number of the current year (Asia/Ho_Chi_Minh). Joins the caller's
     * transaction: the counter row stays locked until it ends, and a rollback releases the number.
     *
     * @return e.g. {@code INV-2026-0001}
     */
    String next();

    /**
     * Formats an invoice number.
     *
     * @param year the number year
     * @param seq  the sequence within the year, from 1
     * @return {@code INV-{year}-{seq}} with the sequence padded to at least 4 digits
     */
    static String format(int year, int seq) {
        return "INV-" + year + "-" + String.format("%04d", seq);
    }
}

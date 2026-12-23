package com.orivo.OS.entity.enums;

/**
 * Payment state of an invoice. CANCELLED (US-125): the project was cancelled before the invoice was paid; it is never
 * payable again, but a late PayOS payment can still make it PAID.
 *
 * @author Claude Code
 */
public enum InvoiceStatus {
    PENDING,
    PAID,
    OVERDUE,
    CANCELLED;

    /**
     * Whether the invoice is still to be paid. Use this for due totals instead of "not PAID".
     *
     * @return true for PENDING and OVERDUE
     */
    public boolean isUnpaid() {
        return this == PENDING || this == OVERDUE;
    }
}

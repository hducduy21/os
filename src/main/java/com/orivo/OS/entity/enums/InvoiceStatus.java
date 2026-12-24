package com.orivo.OS.entity.enums;

/**
 * Payment state of an invoice. CANCELLED (US-125): the project was cancelled before the invoice was paid; it is never
 * payable again, but a late PayOS payment or an admin confirming a transfer reported before the cancel (US-134) can still
 * make it PAID. AWAITING_CONFIRMATION (US-132): the customer reported a SWIFT transfer that no
 * admin has confirmed; still unpaid, but without reminders and pay action.
 *
 * @author Claude Code
 */
public enum InvoiceStatus {
    PENDING,
    PAID,
    OVERDUE,
    CANCELLED,
    AWAITING_CONFIRMATION;

    /**
     * Whether the invoice is still to be paid. Use this for due totals instead of "not PAID".
     *
     * @return true for PENDING, OVERDUE and AWAITING_CONFIRMATION
     */
    public boolean isUnpaid() {
        return this == PENDING || this == OVERDUE || this == AWAITING_CONFIRMATION;
    }
}

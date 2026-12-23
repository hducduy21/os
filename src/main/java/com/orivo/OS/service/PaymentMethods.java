package com.orivo.OS.service;

/**
 * Values stored in {@code invoices.payment_method} (SD-epic-6 §7). {@code null} on a PAID invoice means a legacy
 * admin confirmation made before US-68.
 *
 * @author Claude Code
 */
public final class PaymentMethods {

    /** Paid by the customer through a PayOS QR payment link (webhook). */
    public static final String PAYOS_QR = "PAYOS_QR";

    /** Marked as paid by an admin for a payment made outside the app (US-68). */
    public static final String MANUAL = "MANUAL";

    /** International bank transfer, for projects of GLOBAL customers (SD-epic-15). */
    public static final String SWIFT = "SWIFT";

    private PaymentMethods() {
    }
}

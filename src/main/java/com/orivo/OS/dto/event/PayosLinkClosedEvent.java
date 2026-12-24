package com.orivo.OS.dto.event;

import java.util.UUID;

/**
 * Published when an open PayOS payment link must no longer be paid (US-125, SD-epic-13 §3.5): the invoice was
 * cancelled with its project or voided (US-140), or a new link replaced the old one. Handled after commit by the PayOS link cancel
 * listener (best effort).
 *
 * @param invoiceId      the invoice of the link
 * @param payosOrderCode the PayOS order code of the link to cancel
 * @param reason         the cancellation reason sent to PayOS; never the admin's reason
 * @author Claude Code
 */
public record PayosLinkClosedEvent(UUID invoiceId, Long payosOrderCode, String reason) {

    /** Reason sent to PayOS when the project was cancelled. */
    public static final String PROJECT_CANCELLED = "Project cancelled";

    /** Reason sent to PayOS when an admin voided the invoice. */
    public static final String INVOICE_VOIDED = "Invoice cancelled";

    /** Reason sent to PayOS when a new link was created for the same invoice. */
    public static final String LINK_REPLACED = "Replaced by a new payment link";
}

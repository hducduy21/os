package com.orivo.OS.dto.event;

import java.util.UUID;

/**
 * Published by the admin "mark as paid" confirmation (US-68, SD-epic-6 §7.2) when the invoice still has an open
 * PayOS payment link. Handled after commit by the PayOS link cancel listener (best effort).
 *
 * @param invoiceId      the invoice marked as paid
 * @param payosOrderCode the PayOS order code of the open payment link
 * @author Claude Code
 */
public record InvoiceMarkedPaidEvent(UUID invoiceId, Long payosOrderCode) {
}

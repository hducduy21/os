package com.orivo.OS.dto.response;

import java.math.BigDecimal;

/**
 * Billing summary of a continuous project (US-140, SD-epic-17 §6), in the project currency. Cancelled invoices are not
 * counted.
 *
 * @param invoiceCount      number of period invoices
 * @param pointsBilled      story points on these invoices
 * @param billedAmount      total of these invoices
 * @param paidAmount        total of the paid ones
 * @param outstandingAmount billed minus paid
 * @author Claude Code
 */
public record ProjectBillingResponse(int invoiceCount, long pointsBilled, BigDecimal billedAmount,
                                     BigDecimal paidAmount, BigDecimal outstandingAmount) {
}

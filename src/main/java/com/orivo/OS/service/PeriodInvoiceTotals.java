package com.orivo.OS.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Sums of the period invoices of one project, without CANCELLED ones (US-141, SD-epic-17 §6): one row of a grouped
 * query.
 *
 * @param projectId    the project id
 * @param invoiceCount number of invoices
 * @param storyPoints  points on these invoices
 * @param billed       total amount
 * @param paid         total amount of the PAID ones
 * @author Claude Code
 */
public record PeriodInvoiceTotals(UUID projectId, Long invoiceCount, Long storyPoints, BigDecimal billed,
                                  BigDecimal paid) {
}

package com.orivo.OS.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a period invoice bills (US-140): amount = {@code storyPoints} x {@code pointRate}.
 *
 * @param start       first day of the period
 * @param end         last day of the period, inclusive
 * @param storyPoints delivered story points
 * @param pointRate   rate per point when the invoice was issued, in the invoice currency
 * @param note        note for the customer; may be null
 * @author Claude Code
 */
public record InvoicePeriodResponse(LocalDate start, LocalDate end, Integer storyPoints, BigDecimal pointRate,
                                    String note) {
}

package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Admin dashboard money totals of the projects in one currency (US-32). Never mixed with other currencies.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardCurrencyTotalsResponse {

    /** Sum of {@code paid} of the projects in this currency. */
    private BigDecimal collectedAmount;

    /** Sum of {@code price} of the quoted projects in this currency. */
    private BigDecimal totalValue;

    /** {@code totalValue} minus {@code collectedAmount}. */
    private BigDecimal outstandingAmount;
}

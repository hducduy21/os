package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * A client's money totals for the projects in one currency (US-32). Never mixed with other currencies.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientCurrencyTotalsResponse {

    /** Sum of {@code paid} of this client's projects in this currency. */
    private BigDecimal totalPaid;
}

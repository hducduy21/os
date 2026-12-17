package com.orivo.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Request payload for admin to set the quoted price and the development time on a project.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SetPriceRequest {

    private BigDecimal price;

    /**
     * Development time in whole days, 1..3650 (US-40). Bound as {@link BigDecimal} on purpose so a
     * fractional JSON number such as {@code 5.5} or {@code 5.0} reaches the service and is rejected with
     * {@code INVALID_DEVELOPMENT_DAYS} instead of being truncated to an int; see
     * {@link com.orivo.OS.service.DevelopmentDays#parse(BigDecimal)}.
     */
    private BigDecimal developmentDays;
}

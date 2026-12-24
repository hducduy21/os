package com.orivo.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Request payload for admin to set the rate per story point of a continuous project (US-137). Not annotated on purpose:
 * the service answers with the price error codes, see {@link com.orivo.OS.service.PointRates#validate}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SetPointRateRequest {

    /** Rate in the project currency. */
    private BigDecimal pointRate;
}

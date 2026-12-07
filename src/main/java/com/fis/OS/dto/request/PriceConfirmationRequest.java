package com.fis.OS.dto.request;

import com.fis.OS.entity.enums.PriceDecision;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for a customer confirming the admin's price estimate or asking for a re-estimate.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class PriceConfirmationRequest {

    /** Required: CONFIRMED or RE_ESTIMATE (null -> 400 {@code VALIDATION_ERROR}, US-10). */
    @NotNull(message = ValidationRules.REQUIRED)
    private PriceDecision status;
}

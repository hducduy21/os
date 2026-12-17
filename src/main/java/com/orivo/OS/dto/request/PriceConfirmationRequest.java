package com.orivo.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.orivo.OS.entity.enums.PriceDecision;
import jakarta.validation.constraints.NotNull;
import lombok.NoArgsConstructor;

/**
 * Request payload for a customer confirming the admin's price estimate or asking for a re-estimate.
 * The raw JSON {@code status} string is kept so that Bean Validation only rejects a missing/null
 * status (400 {@code VALIDATION_ERROR}, US-10), while a sent but unknown value (e.g. {@code "MAYBE"})
 * reaches the service and is answered with 400 {@code INVALID_PRICE_CONFIRMATION_STATUS} (BUG-059).
 *
 * @author Claude Code
 */
@NoArgsConstructor
public class PriceConfirmationRequest {

    /** Raw status as sent; null only when missing or JSON null. */
    @NotNull(message = ValidationRules.REQUIRED)
    private String status;

    /**
     * Returns the parsed decision.
     *
     * @return CONFIRMED / RE_ESTIMATE, or null when the status is missing or not a known value
     */
    public PriceDecision getStatus() {
        return PriceDecision.fromValue(status);
    }

    /**
     * Sets the decision (programmatic use).
     *
     * @param decision the decision, null clears it
     */
    public void setStatus(PriceDecision decision) {
        this.status = decision == null ? null : decision.name();
    }

    /**
     * JSON setter: keeps the raw value so an unknown status is distinguishable from a missing one.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("status")
    public void setRawStatus(String raw) {
        this.status = raw;
    }
}

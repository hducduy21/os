package com.orivo.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.orivo.OS.entity.enums.PriceDecision;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Body of {@code POST /api/change-requests/{crId}/price-confirmation} (US-26, SD-epic-4-change-request §3.2): the
 * owner's decision plus the price and deposit being viewed (stale-price guard). {@code status} keeps the raw JSON
 * string like {@link PriceConfirmationRequest}: missing/null -> 400 {@code VALIDATION_ERROR}, a sent unknown value
 * (incl. {@code ""}) -> 400 {@code INVALID_PRICE_CONFIRMATION_STATUS} from the service. {@code price} and
 * {@code deposit} are required ({@code VALIDATION_ERROR}).
 *
 * @author Claude Code
 */
@NoArgsConstructor
public class ChangeRequestPriceDecisionRequest {

    /** Raw status as sent; null only when missing or JSON null. */
    @NotNull(message = ValidationRules.REQUIRED)
    private String status;

    /** The price the owner is viewing. */
    @Getter
    @Setter
    @NotNull(message = ValidationRules.REQUIRED)
    private BigDecimal price;

    /** The deposit the owner is viewing. */
    @Getter
    @Setter
    @NotNull(message = ValidationRules.REQUIRED)
    private BigDecimal deposit;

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

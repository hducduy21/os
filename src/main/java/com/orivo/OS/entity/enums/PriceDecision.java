package com.orivo.OS.entity.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Customer's decision on the admin's price estimate (body of {@code POST /api/projects/{id}/price-confirmation}).
 *
 * @author Claude Code
 */
public enum PriceDecision {
    /** Accept the estimate; the deposit invoice is issued and the price is locked. */
    CONFIRMED,
    /** Ask the admin to re-estimate the price. */
    RE_ESTIMATE;

    /**
     * Lenient JSON parsing: an unknown value maps to null so the service answers
     * {@code INVALID_PRICE_CONFIRMATION_STATUS} (400) instead of a body-parse error.
     *
     * @param value raw JSON string
     * @return the matching decision, or null if unknown/blank
     */
    @JsonCreator
    public static PriceDecision fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (PriceDecision decision : values()) {
            if (decision.name().equals(value)) {
                return decision;
            }
        }
        return null;
    }
}

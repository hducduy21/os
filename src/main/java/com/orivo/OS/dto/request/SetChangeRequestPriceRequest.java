package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Body of {@code PATCH /api/admin/change-requests/{crId}/price} (US-26). Deliberately unannotated, like
 * {@link SetPriceRequest}: every rule is checked by {@code ChangeRequestPriceRules} so the specific codes
 * ({@code PRICE_NOT_POSITIVE}, {@code PRICE_OUT_OF_RANGE}, {@code PRICE_DECIMALS_NOT_ALLOWED},
 * {@code INVALID_DEPOSIT}) are returned instead of {@code VALIDATION_ERROR}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SetChangeRequestPriceRequest {

    /** The CR price in the CR currency; required, > 0, <= 9999999999.99, whole for VND. */
    private BigDecimal price;

    /** The CR deposit; null means 0; 0 <= deposit <= price, whole for VND. */
    private BigDecimal deposit;
}

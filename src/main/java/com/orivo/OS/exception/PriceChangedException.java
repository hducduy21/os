package com.orivo.OS.exception;

import com.orivo.OS.dto.response.ChangeRequestPriceChangedData;
import lombok.Getter;

/**
 * 409 {@link ErrorCode#PRICE_CHANGED}: the price or deposit the owner decided on differs from the stored CR terms
 * (stale-price guard, US-26, SD-epic-4-change-request §3.2). Carries the current terms as the response {@code data}.
 *
 * @author Claude Code
 */
@Getter
public class PriceChangedException extends AppException {

    private final transient ChangeRequestPriceChangedData current;

    /**
     * Creates the exception with the CR's current terms.
     *
     * @param current the current price, deposit and currency
     */
    public PriceChangedException(ChangeRequestPriceChangedData current) {
        super(ErrorCode.PRICE_CHANGED);
        this.current = current;
    }
}

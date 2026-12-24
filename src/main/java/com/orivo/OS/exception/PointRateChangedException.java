package com.orivo.OS.exception;

import com.orivo.OS.dto.response.PointRateChangedData;
import lombok.Getter;

/**
 * 409 {@link ErrorCode#POINT_RATE_CHANGED}: the customer confirmed a rate that is no longer the stored one (US-137,
 * SD-epic-17 §2). Carries the current rate as the response {@code data}.
 *
 * @author Claude Code
 */
@Getter
public class PointRateChangedException extends AppException {

    private final transient PointRateChangedData current;

    /**
     * Creates the exception with the current rate.
     *
     * @param current the current rate and currency
     */
    public PointRateChangedException(PointRateChangedData current) {
        super(ErrorCode.POINT_RATE_CHANGED);
        this.current = current;
    }
}

package com.orivo.OS.exception;

import com.orivo.OS.dto.response.PeriodOverlapData;
import lombok.Getter;

/**
 * 409 {@link ErrorCode#PERIOD_OVERLAP}: the period of a new invoice overlaps other period invoices and the admin did not
 * accept it (US-140, SD-epic-17 §4). Carries these invoices as the response {@code data}.
 *
 * @author Claude Code
 */
@Getter
public class PeriodOverlapException extends AppException {

    private final transient PeriodOverlapData overlap;

    /**
     * Creates the exception with the overlapping invoices.
     *
     * @param overlap the overlapping invoices
     */
    public PeriodOverlapException(PeriodOverlapData overlap) {
        super(ErrorCode.PERIOD_OVERLAP);
        this.overlap = overlap;
    }
}

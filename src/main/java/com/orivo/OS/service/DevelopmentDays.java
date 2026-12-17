package com.orivo.OS.service;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.math.BigDecimal;

/**
 * Validation of the development time the admin enters with the price (US-40, SD-epic-3 §13):
 * a whole number of days from {@value #MIN_DAYS} to {@value #MAX_DAYS}.
 * <p>
 * The request binds the value as {@link BigDecimal} so that Jackson never truncates a fractional
 * number: anything with a fractional part in its JSON form ({@code 5.5}, and also {@code 5.0}, i.e.
 * scale &gt; 0) is rejected rather than coerced to an int.
 *
 * @author Claude Code
 */
public final class DevelopmentDays {

    /** Smallest accepted number of days. */
    public static final int MIN_DAYS = 1;

    /** Largest accepted number of days (10 years). */
    public static final int MAX_DAYS = 3650;

    private static final BigDecimal MIN = BigDecimal.valueOf(MIN_DAYS);
    private static final BigDecimal MAX = BigDecimal.valueOf(MAX_DAYS);

    private DevelopmentDays() {
    }

    /**
     * Validates and converts the requested development days.
     *
     * @param value the raw request value
     * @return the number of days
     * @throws AppException {@code INVALID_DEVELOPMENT_DAYS} if the value is missing, has a fractional
     *                      part (scale &gt; 0) or is outside {@value #MIN_DAYS}..{@value #MAX_DAYS}
     */
    public static int parse(BigDecimal value) {
        if (value == null || value.scale() > 0 || value.compareTo(MIN) < 0 || value.compareTo(MAX) > 0) {
            throw new AppException(ErrorCode.INVALID_DEVELOPMENT_DAYS);
        }
        return value.intValueExact();
    }
}

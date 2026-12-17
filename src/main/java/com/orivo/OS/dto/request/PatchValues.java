package com.orivo.OS.dto.request;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Parsing rules for clearable, non-string fields of a partial update (BUG-021). The JSON value arrives as an
 * untyped {@code Object} (JSON null, string, number, ...):
 * <ul>
 *   <li>JSON null or absent: keep the stored value (the setter is not even called when absent);</li>
 *   <li>a blank string ({@code ""} or whitespace only): clear the stored value ({@link #isClear(Object)});</li>
 *   <li>anything else: parsed with the same rules Jackson applied before; a value that cannot be parsed throws
 *       {@link IllegalArgumentException}, which Jackson reports as an unreadable body (400
 *       {@code MALFORMED_REQUEST_BODY}, unchanged behaviour).</li>
 * </ul>
 *
 * @author Claude Code
 */
public final class PatchValues {

    private PatchValues() {
    }

    /**
     * Tells whether a raw JSON value asks to clear the field.
     *
     * @param raw the raw JSON value
     * @return true for a blank string
     */
    public static boolean isClear(Object raw) {
        return raw instanceof String text && text.isBlank();
    }

    /**
     * Parses a decimal: a JSON number or a numeric string.
     *
     * @param raw   the raw, non-null, non-blank JSON value
     * @param field the field name (for the error message)
     * @return the value
     * @throws IllegalArgumentException if the value is not a number
     */
    public static BigDecimal toDecimal(Object raw, String field) {
        if (raw instanceof BigDecimal decimal) {
            return decimal;
        }
        if (raw instanceof BigInteger integer) {
            return new BigDecimal(integer);
        }
        if (raw instanceof Integer || raw instanceof Long || raw instanceof Short || raw instanceof Byte) {
            return BigDecimal.valueOf(((Number) raw).longValue());
        }
        if (raw instanceof Double || raw instanceof Float) {
            double value = ((Number) raw).doubleValue();
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw invalid(field);
            }
            // shortest decimal representation of the parsed JSON number (e.g. 0.1 stays 0.1)
            return new BigDecimal(raw.toString());
        }
        if (raw instanceof String text) {
            try {
                return new BigDecimal(text.strip());
            } catch (NumberFormatException e) {
                throw invalid(field);
            }
        }
        throw invalid(field);
    }

    /**
     * Parses an ISO-8601 date ({@code yyyy-MM-dd}).
     *
     * @param raw   the raw, non-null, non-blank JSON value
     * @param field the field name (for the error message)
     * @return the date
     * @throws IllegalArgumentException if the value is not an ISO date string
     */
    public static LocalDate toDate(Object raw, String field) {
        if (raw instanceof String text) {
            try {
                return LocalDate.parse(text.strip());
            } catch (DateTimeParseException e) {
                throw invalid(field);
            }
        }
        throw invalid(field);
    }

    /**
     * Parses an enum constant by its exact (case-sensitive) name, as Jackson does by default.
     *
     * @param raw   the raw, non-null, non-blank JSON value
     * @param type  the enum type
     * @param field the field name (for the error message)
     * @param <E>   the enum type
     * @return the constant
     * @throws IllegalArgumentException if the value is not a constant name
     */
    public static <E extends Enum<E>> E toEnum(Object raw, Class<E> type, String field) {
        if (raw instanceof String text) {
            try {
                return Enum.valueOf(type, text);
            } catch (IllegalArgumentException e) {
                throw invalid(field);
            }
        }
        throw invalid(field);
    }

    private static IllegalArgumentException invalid(String field) {
        return new IllegalArgumentException("Invalid value for '" + field + "'");
    }
}

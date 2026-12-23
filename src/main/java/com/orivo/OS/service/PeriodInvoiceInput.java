package com.orivo.OS.service;

import com.orivo.OS.dto.request.PeriodInvoiceRequest;
import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.exception.FieldValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Validated input of a new period invoice (US-140, SD-epic-17 §4). Never log the note.
 *
 * @param requestId     client id of the form
 * @param periodStart   first day of the period
 * @param periodEnd     last day of the period, not before the start
 * @param storyPoints   delivered points, 1..{@value #MAX_POINTS}
 * @param note          the trimmed note; null when none
 * @param acceptOverlap whether an overlap with other period invoices is accepted
 * @author Claude Code
 */
public record PeriodInvoiceInput(UUID requestId, LocalDate periodStart, LocalDate periodEnd, int storyPoints,
                                 String note, boolean acceptOverlap) {

    /** Most points of one invoice; with {@link PointRates#MAX_RATE} the amount still fits {@code DECIMAL(12,2)}. */
    public static final int MAX_POINTS = 10_000;

    private static final int ISO_DATE_LENGTH = 10;
    private static final String DATE_INVALID = "must be a date in the format YYYY-MM-DD";
    private static final String END_BEFORE_START = "must not be before the start of the period";
    private static final String POINTS_INVALID = "must be a whole number from 1 to " + MAX_POINTS;

    /**
     * Checks the request; nothing is loaded and all field errors are reported at once.
     *
     * @param request the request body; null counts as every field missing
     * @return the validated input
     * @throws FieldValidationException {@code VALIDATION_ERROR} with
     *         {@code fieldErrors.requestId|periodStart|periodEnd|storyPoints|note}
     */
    public static PeriodInvoiceInput from(PeriodInvoiceRequest request) {
        PeriodInvoiceRequest in = request != null ? request : new PeriodInvoiceRequest();
        Map<String, String> errors = new LinkedHashMap<>();

        if (in.getRequestId() == null) {
            errors.put("requestId", ValidationRules.REQUIRED);
        }
        LocalDate start = parseDate("periodStart", in.getPeriodStart(), errors);
        LocalDate end = parseDate("periodEnd", in.getPeriodEnd(), errors);
        if (start != null && end != null && end.isBefore(start)) {
            errors.put("periodEnd", END_BEFORE_START);
        }
        if (in.getStoryPoints() == null) {
            errors.put("storyPoints", ValidationRules.REQUIRED);
        } else if (!isValidPoints(in.getStoryPoints())) {
            errors.put("storyPoints", POINTS_INVALID);
        }
        String note = ReasonText.normalize(in.getNote());
        if (note != null && note.isEmpty()) {
            note = null;
        }
        if (note != null) {
            ReasonText.error(note).ifPresent(error -> errors.put("note", error));
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
        return new PeriodInvoiceInput(in.getRequestId(), start, end, in.getStoryPoints().intValueExact(), note,
                Boolean.TRUE.equals(in.getAcceptOverlap()));
    }

    /** The range is checked first, so a huge exponent never reaches the scale check. */
    private static boolean isValidPoints(BigDecimal points) {
        return points.compareTo(BigDecimal.ONE) >= 0 && points.compareTo(BigDecimal.valueOf(MAX_POINTS)) <= 0
                && points.stripTrailingZeros().scale() <= 0;
    }

    private static LocalDate parseDate(String field, String raw, Map<String, String> errors) {
        if (raw == null || raw.isBlank()) {
            errors.put(field, ValidationRules.REQUIRED);
            return null;
        }
        String value = raw.strip();
        if (value.length() == ISO_DATE_LENGTH) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException e) {
                // reported below, without the value
            }
        }
        errors.put(field, DATE_INVALID);
        return null;
    }
}

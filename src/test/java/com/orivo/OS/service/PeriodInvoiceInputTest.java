package com.orivo.OS.service;

import com.orivo.OS.dto.request.PeriodInvoiceRequest;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests for {@link PeriodInvoiceInput} (US-140).
 *
 * @author Claude Code
 */
class PeriodInvoiceInputTest {

    private static PeriodInvoiceRequest.PeriodInvoiceRequestBuilder valid() {
        return PeriodInvoiceRequest.builder().requestId(UUID.randomUUID()).periodStart("2026-12-01")
                .periodEnd("2026-12-15").storyPoints(new BigDecimal("5"));
    }

    private static Map<String, String> errorsOf(PeriodInvoiceRequest request) {
        return catchThrowableOfType(FieldValidationException.class, () -> PeriodInvoiceInput.from(request))
                .getFieldErrors();
    }

    @Test
    void from_validRequest_trimsAndDefaultsOverlapToFalse() {
        UUID requestId = UUID.randomUUID();

        PeriodInvoiceInput input = PeriodInvoiceInput.from(valid().requestId(requestId)
                .periodStart(" 2026-12-01 ").note("  line1\r\nline2 ").build());

        assertThat(input).isEqualTo(new PeriodInvoiceInput(requestId, LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 15), 5, "line1\nline2", false));
    }

    @Test
    void from_oneDayPeriodBlankNoteAndAcceptedOverlap_isValid() {
        PeriodInvoiceInput input = PeriodInvoiceInput.from(
                valid().periodEnd("2026-12-01").note("   ").acceptOverlap(true).build());

        assertThat(input.periodEnd()).isEqualTo(input.periodStart());
        assertThat(input.note()).isNull();
        assertThat(input.acceptOverlap()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    void from_nullRequest_reportsEveryRequiredField(PeriodInvoiceRequest request) {
        assertThat(errorsOf(request)).containsOnlyKeys("requestId", "periodStart", "periodEnd", "storyPoints");
    }

    @Test
    void from_endBeforeStart_isAnErrorOnEnd() {
        assertThat(errorsOf(valid().periodEnd("2026-11-30").build())).containsOnlyKeys("periodEnd");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "01/12/2026", "2026-13-01", "2026-02-30", "+12026-12-01"})
    void from_badDate_isAnErrorOnThatField(String date) {
        assertThat(errorsOf(valid().periodStart(date).build())).containsOnlyKeys("periodStart");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "10000", "5.0"})
    void from_pointsInRange_areAccepted(String points) {
        assertThat(PeriodInvoiceInput.from(valid().storyPoints(new BigDecimal(points)).build()).storyPoints())
                .isEqualTo(new BigDecimal(points).intValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "10001", "5.5", "1e1000000", "1e-1000000"})
    void from_pointsOutOfRange_areRejected(String points) {
        assertThat(errorsOf(valid().storyPoints(new BigDecimal(points)).build())).containsOnlyKeys("storyPoints");
    }

    @Test
    void from_noteLengthBoundary() {
        assertThat(PeriodInvoiceInput.from(valid().note("a".repeat(1000)).build()).note()).hasSize(1000);
        assertThat(errorsOf(valid().note("a".repeat(1001)).build())).containsOnlyKeys("note");
    }
}

package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PayosWebhookGuard} (US-2).
 *
 * @author Claude Code
 */
class PayosWebhookGuardTest {

    // ---- hasVerifiableShape ----

    @Test
    void hasVerifiableShape_nullPayload_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(null)).isFalse();
    }

    @Test
    void hasVerifiableShape_emptyPayload_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of())).isFalse();
    }

    @Test
    void hasVerifiableShape_missingSignature_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("data", Map.of()))).isFalse();
    }

    @Test
    void hasVerifiableShape_nullSignature_isFalse() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("signature", null);
        payload.put("data", Map.of());
        assertThat(PayosWebhookGuard.hasVerifiableShape(payload)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void hasVerifiableShape_blankSignature_isFalse(String signature) {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", signature, "data", Map.of()))).isFalse();
    }

    @Test
    void hasVerifiableShape_nonStringSignature_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", 123, "data", Map.of()))).isFalse();
    }

    @Test
    void hasVerifiableShape_missingData_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", "sig"))).isFalse();
    }

    @Test
    void hasVerifiableShape_nullData_isFalse() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("signature", "sig");
        payload.put("data", null);
        assertThat(PayosWebhookGuard.hasVerifiableShape(payload)).isFalse();
    }

    @Test
    void hasVerifiableShape_nonMapData_isFalse() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", "sig", "data", "text"))).isFalse();
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", "sig", "data", java.util.List.of()))).isFalse();
    }

    @Test
    void hasVerifiableShape_signatureAndMapData_isTrue() {
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", "sig", "data", Map.of()))).isTrue();
        assertThat(PayosWebhookGuard.hasVerifiableShape(Map.of("signature", "sig", "data", Map.of("orderCode", 1L)))).isTrue();
    }

    // ---- isSuccess ----

    @Test
    void isSuccess_bothCodesZeroZero_isTrue() {
        assertThat(PayosWebhookGuard.isSuccess("00", "00")).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"00,01", "01,00", "01,01", "0,00", "00,0", "99,99", "' 00',00", "00,'00 '"})
    void isSuccess_anyOtherCodeCombination_isFalse(String top, String data) {
        assertThat(PayosWebhookGuard.isSuccess(top, data)).isFalse();
    }

    @Test
    void isSuccess_nullCodes_isFalse() {
        assertThat(PayosWebhookGuard.isSuccess(null, "00")).isFalse();
        assertThat(PayosWebhookGuard.isSuccess("00", null)).isFalse();
        assertThat(PayosWebhookGuard.isSuccess(null, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void isSuccess_blankCodes_isFalse(String blank) {
        assertThat(PayosWebhookGuard.isSuccess(blank, "00")).isFalse();
        assertThat(PayosWebhookGuard.isSuccess("00", blank)).isFalse();
        assertThat(PayosWebhookGuard.isSuccess(blank, blank)).isFalse();
    }

    // ---- amountMatches ----

    @ParameterizedTest
    @CsvSource({
            "495, 495, true",
            "495.00, 495, true",
            "50000000.00, 50000000, true",
            "495, 494, false",
            "495, 496, false",
            "495, 0, false",
            "495, -495, false",
            "495.49, 495, true",
            "495.49, 496, false",
            "495.50, 496, true",     // HALF_UP boundary
            "495.50, 495, false",
            "495.51, 496, true",
            "0.50, 1, true",
            "0.49, 0, true",
            "-0.50, -1, true"        // HALF_UP rounds away from zero
    })
    void amountMatches_roundsInvoiceAmountHalfUpToWholeUnits(String invoice, long received, boolean expected) {
        assertThat(PayosWebhookGuard.amountMatches(received, new BigDecimal(invoice))).isEqualTo(expected);
    }

    @Test
    void amountMatches_nullReceived_isFalse() {
        assertThat(PayosWebhookGuard.amountMatches(null, new BigDecimal("495"))).isFalse();
    }

    @Test
    void amountMatches_nullInvoiceAmount_isFalse() {
        assertThat(PayosWebhookGuard.amountMatches(495L, null)).isFalse();
        assertThat(PayosWebhookGuard.amountMatches(null, null)).isFalse();
    }

    @Test
    void amountMatches_invoiceAmountOverflowingLong_isMismatch() {
        BigDecimal huge = new BigDecimal("9223372036854775808"); // Long.MAX_VALUE + 1
        assertThat(PayosWebhookGuard.amountMatches(Long.MAX_VALUE, huge)).isFalse();
        assertThat(PayosWebhookGuard.amountMatches(Long.MIN_VALUE, huge)).isFalse();
    }

    @Test
    void amountMatches_longMaxValue_matches() {
        assertThat(PayosWebhookGuard.amountMatches(Long.MAX_VALUE, new BigDecimal(Long.MAX_VALUE))).isTrue();
    }

    // ---- expectedAmount ----

    @ParameterizedTest
    @CsvSource({"495,495", "495.49,495", "495.50,496", "0.5,1", "0,0"})
    void expectedAmount_isHalfUpWholeUnits(String invoice, long expected) {
        assertThat(PayosWebhookGuard.expectedAmount(new BigDecimal(invoice))).isEqualTo(expected);
    }

    @Test
    void expectedAmount_nullOrOverflow_isNull() {
        assertThat(PayosWebhookGuard.expectedAmount(null)).isNull();
        assertThat(PayosWebhookGuard.expectedAmount(new BigDecimal("9223372036854775808"))).isNull();
        assertThat(PayosWebhookGuard.expectedAmount(new BigDecimal("-9223372036854775809"))).isNull();
    }
}

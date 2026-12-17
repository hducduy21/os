package com.orivo.OS.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Pure checks applied to a signature-verified PayOS webhook before an invoice is marked PAID
 * (US-2, SD-epic-1 §3 US-2). No PayOS SDK types in the API so the rules are unit-testable on their own.
 *
 * @author Claude Code
 */
public final class PayosWebhookGuard {

    /** PayOS result code for a successful payment. */
    public static final String SUCCESS_CODE = "00";

    private PayosWebhookGuard() {
    }

    /**
     * Returns true when the raw webhook body carries the fields needed for signature verification:
     * a non-blank string {@code signature} and an object {@code data} (BUG-038, BUG-039).
     * The PayOS SDK fails with an unchecked exception (500) instead of a signature error when they are absent.
     *
     * @param payload the raw webhook body; may be null
     * @return whether the body is structurally verifiable
     */
    public static boolean hasVerifiableShape(Map<String, Object> payload) {
        if (payload == null) {
            return false;
        }
        return payload.get("signature") instanceof String signature
                && !signature.isBlank()
                && payload.get("data") instanceof Map<?, ?>;
    }

    /**
     * Returns true only when both the top-level webhook code and the {@code data.code} are {@code "00"}.
     *
     * @param topLevelCode the top-level {@code code} of the webhook body; may be null
     * @param dataCode     the {@code data.code} of the webhook body; may be null
     * @return whether PayOS reports a successful payment
     */
    public static boolean isSuccess(String topLevelCode, String dataCode) {
        return SUCCESS_CODE.equals(topLevelCode) && SUCCESS_CODE.equals(dataCode);
    }

    /**
     * Returns true when the paid amount equals the invoice amount rounded to whole units with HALF_UP,
     * the same rounding used when the PayOS payment link is created.
     *
     * @param received      the amount reported by PayOS ({@code data.amount}); may be null
     * @param invoiceAmount the stored invoice amount; may be null
     * @return whether the amounts match; false when either is null or the invoice amount does not fit a long
     */
    public static boolean amountMatches(Long received, BigDecimal invoiceAmount) {
        if (received == null || invoiceAmount == null) {
            return false;
        }
        Long expected = expectedAmount(invoiceAmount);
        return expected != null && expected.longValue() == received.longValue();
    }

    /**
     * Returns the whole-unit amount PayOS is expected to report for an invoice amount (HALF_UP).
     *
     * @param invoiceAmount the stored invoice amount; may be null
     * @return the expected amount, or null when the amount is null or does not fit a long
     */
    public static Long expectedAmount(BigDecimal invoiceAmount) {
        if (invoiceAmount == null) {
            return null;
        }
        try {
            return invoiceAmount.setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }
}

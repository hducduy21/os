package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response payload describing a PayOS QR payment link for an invoice.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayOsPaymentResponse {

    private UUID invoiceId;
    private Long orderCode;

    /** Whole VND amount to pay, i.e. the amount in the QR code (US-131). */
    private BigDecimal amount;

    /** Amount of the invoice in {@link #invoiceCurrency}. */
    private BigDecimal invoiceAmount;
    private BudgetCurrency invoiceCurrency;

    /** VND per USD used for {@link #amount}; null for a VND invoice. */
    private BigDecimal exchangeRate;

    /** Hosted PayOS checkout page, usable as a fallback if the QR can't be scanned. */
    private String checkoutUrl;

    /** Raw QR content string — render this as a QR code image on the client to scan and pay. */
    private String qrCode;

    private Instant expiredAt;
}

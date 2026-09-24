package com.fis.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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
    private BigDecimal amount;

    /** Hosted PayOS checkout page, usable as a fallback if the QR can't be scanned. */
    private String checkoutUrl;

    /** Raw QR content string — render this as a QR code image on the client to scan and pay. */
    private String qrCode;

    private LocalDateTime expiredAt;
}

package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.InvoiceStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Invoice of a Change Request: the deposit invoice created at Orivo sign when the deposit is greater than 0
 * (SD-epic-4-change-request §7, US-30) and the balance invoice created at completion (US-65, §15.4).
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChangeRequestDepositInvoiceResponse {
    private UUID id;
    private String invoiceNumber;
    private BigDecimal amount;
    private InvoiceStatus status;
    private Instant dueAt;
    /** How the invoice was paid ({@code MANUAL}, {@code PAYOS_QR}); null while unpaid or for legacy confirms. */
    private String paymentMethod;
}

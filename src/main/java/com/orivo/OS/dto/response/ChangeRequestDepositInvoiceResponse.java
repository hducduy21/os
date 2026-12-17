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
 * Deposit invoice of a Change Request, created at Orivo sign when the deposit is greater than 0
 * (SD-epic-4-change-request §7, US-30).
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
}

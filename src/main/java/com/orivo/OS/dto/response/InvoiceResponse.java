package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Response payload for a single invoice.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceResponse {

    private java.util.UUID id;
    private String invoiceNumber;
    private java.util.UUID projectId;
    private String projectName;
    private String projectCode;

    /** Full name of the project's customer. */
    private String customerName;
    private InvoiceKind kind;
    private BigDecimal amount;

    /** Currency of the amount = the project currency (US-32); a null stored value is returned as VND. */
    private BudgetCurrency currency;
    private InvoiceStatus status;
    private String paymentMethod;
    private Instant paidAt;
    private Instant dueAt;

    /** When the invoice was cancelled with its project (US-125) or voided (US-140); with status PAID it means "paid after cancel". */
    private Instant cancelledAt;
    /** Why a period invoice was voided (US-140), written for the customer; null when cancelled with the project. */
    private String cancelReason;
    private Instant createdAt;

    /** When the customer reported the SWIFT transfer (US-132); null without a current claim. */
    private Instant transferReportedAt;

    /** When an admin returned the last report as not received (US-133); cleared by a new report. */
    private Instant transferRejectedAt;

    /** Why it was returned; written for the customer. */
    private String transferRejectionReason;

    /** Current PayOS order code (US-42); null if no payment link was ever created. */
    private Long orderCode;

    /** Change Request of a CR deposit invoice (US-30); null for project invoices. */
    private java.util.UUID changeRequestId;

    /** Display code of that Change Request ({@code CR-01}); null for project invoices. */
    private String changeRequestCode;

    /** Billed period and points of a PERIOD invoice (US-140); null for other kinds. */
    private InvoicePeriodResponse period;

    /**
     * What the customer pays or paid (US-131): stored values, or a live quote while unpaid. Null when the invoice
     * cannot be paid online, was cancelled without a reported transfer, or was paid before the values were stored.
     */
    private InvoiceSettlement settlement;
}

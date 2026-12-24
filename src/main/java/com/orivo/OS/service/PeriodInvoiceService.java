package com.orivo.OS.service;

import com.orivo.OS.dto.request.PeriodInvoiceRequest;

import java.util.UUID;

/**
 * Invoices for the story points of one period of a continuous project (US-140, SD-epic-17 §4).
 *
 * @author Claude Code
 */
public interface PeriodInvoiceService {

    /**
     * Issues a PENDING invoice of points x locked rate, due {@link InvoiceTerms#PERIOD_DUE_DAYS} days from now, and
     * notifies the owner. A {@code requestId} already used on this project returns its invoice without a write, whatever
     * the project status is now.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @param request   the request body
     * @return the ID of the new or already created invoice
     * @throws com.orivo.OS.exception.AppException {@code VALIDATION_ERROR}, {@code PROJECT_NOT_FOUND},
     *         {@code DATA_CONFLICT} (id used on another project), {@code PROJECT_PAUSED}, {@code PROJECT_NOT_ACTIVE},
     *         {@code WRONG_CONTRACT_MODEL}, {@code INVALID_STEP}, {@code PERIOD_OVERLAP}
     */
    UUID create(UUID projectId, UUID adminId, PeriodInvoiceRequest request);

    /**
     * Voids an unpaid period invoice in any project status: CANCELLED with the reason, open PayOS link closed after
     * commit, owner notified.
     *
     * @param invoiceId the invoice ID
     * @param adminId   the acting admin
     * @param reason    the reason as sent, shown to the customer
     * @throws com.orivo.OS.exception.AppException {@code VALIDATION_ERROR}, {@code INVOICE_NOT_FOUND},
     *         {@code INVOICE_NOT_VOIDABLE} (another kind), {@code TRANSFER_AWAITING_CONFIRMATION},
     *         {@code PAYMENT_ALREADY_PROCESSED}, {@code INVOICE_CANCELLED}
     */
    void voidInvoice(UUID invoiceId, UUID adminId, String reason);
}

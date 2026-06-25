package com.fis.OS.service;

import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;

import java.util.List;
import java.util.UUID;

/**
 * Service interface for invoice management and payment processing.
 *
 * @author Claude Code
 */
public interface InvoiceService {

    /**
     * Returns all invoices belonging to the currently authenticated customer.
     *
     * @return list of invoice responses
     */
    List<InvoiceResponse> getMyInvoices();

    /**
     * Returns aggregated invoice statistics for the currently authenticated customer.
     *
     * @return invoice statistics response
     */
    InvoiceStatsResponse getMyInvoiceStats();

    /**
     * Marks an invoice as paid by the currently authenticated customer.
     *
     * @param invoiceId the invoice ID
     * @param request   payment details including the payment method
     * @return the updated invoice response
     */
    InvoiceResponse payInvoice(UUID invoiceId, PayInvoiceRequest request);

    /**
     * Returns all invoices across all customers (admin only).
     *
     * @return list of all invoice responses
     */
    List<InvoiceResponse> getAllInvoices();

    /**
     * Admin confirms receipt of payment for a given invoice.
     *
     * @param invoiceId the invoice ID
     * @return the updated invoice response
     */
    InvoiceResponse confirmPayment(UUID invoiceId);
}

package com.orivo.OS.service;

import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.InvoiceStatsResponse;
import com.orivo.OS.dto.response.PayOsPaymentResponse;

import java.util.List;
import java.util.Map;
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

    /**
     * Creates (or reuses a still-valid) PayOS QR payment link for the given invoice, so the
     * currently authenticated customer can scan it to pay. Only for projects of VIETNAM customers; a USD invoice is
     * converted to VND at the server rate (US-131).
     *
     * @param invoiceId the invoice ID
     * @return the PayOS payment link details, including the QR content to render
     */
    PayOsPaymentResponse createPayosPayment(UUID invoiceId);

    /**
     * The customer reports the SWIFT transfer of an invoice ("I have transferred", US-132): the invoice waits for an
     * admin and stays unpaid. Repeating it changes nothing.
     *
     * @param invoiceId the invoice ID
     * @return the invoice response
     */
    InvoiceResponse reportTransfer(UUID invoiceId);

    /**
     * Verifies and processes a PayOS webhook callback, marking the matching invoice as paid.
     *
     * @param payload the raw webhook payload as sent by PayOS
     */
    void handlePayosWebhook(Map<String, Object> payload);
}

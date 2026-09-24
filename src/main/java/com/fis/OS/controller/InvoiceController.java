package com.fis.OS.controller;

import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.dto.response.PayOsPaymentResponse;
import com.fis.OS.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for invoice management and payment operations.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/invoices")
@RequiredArgsConstructor
@Slf4j
public class InvoiceController {

    private final InvoiceService invoiceService;

    /**
     * Returns all invoices belonging to the currently authenticated customer.
     *
     * @return list of invoice responses wrapped in ApiResponse
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<InvoiceResponse>>> getMyInvoices() {
        log.info("getMyInvoices - start");
        List<InvoiceResponse> invoices = invoiceService.getMyInvoices();
        log.info("getMyInvoices - end");
        return ResponseEntity.ok(ApiResponse.success(invoices, "Invoices retrieved successfully"));
    }

    /**
     * Returns aggregated invoice statistics for the currently authenticated customer.
     *
     * @return invoice statistics wrapped in ApiResponse
     */
    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<InvoiceStatsResponse>> getMyInvoiceStats() {
        log.info("getMyInvoiceStats - start");
        InvoiceStatsResponse stats = invoiceService.getMyInvoiceStats();
        log.info("getMyInvoiceStats - end");
        return ResponseEntity.ok(ApiResponse.success(stats, "Invoice stats retrieved successfully"));
    }

    /**
     * Initiates payment for a specific invoice.
     *
     * @param id      the invoice ID
     * @param request payment details
     * @return updated invoice response wrapped in ApiResponse
     */
    @PostMapping("/{id}/pay")
    @PreAuthorize("@resourceAccess.isInvoiceOwner(#id, authentication)")
    public ResponseEntity<ApiResponse<InvoiceResponse>> payInvoice(
            @PathVariable UUID id,
            @RequestBody PayInvoiceRequest request) {
        log.info("payInvoice - start");
        InvoiceResponse invoice = invoiceService.payInvoice(id, request);
        log.info("payInvoice - end");
        return ResponseEntity.ok(ApiResponse.success(invoice, "Invoice paid successfully"));
    }

    /**
     * Creates (or reuses a still-valid) PayOS QR payment link for an invoice.
     *
     * @param id the invoice ID
     * @return the PayOS payment link details wrapped in ApiResponse
     */
    @PostMapping("/{id}/payos")
    @PreAuthorize("@resourceAccess.isInvoiceOwner(#id, authentication)")
    public ResponseEntity<ApiResponse<PayOsPaymentResponse>> createPayosPayment(@PathVariable UUID id) {
        log.info("createPayosPayment - start");
        PayOsPaymentResponse payment = invoiceService.createPayosPayment(id);
        log.info("createPayosPayment - end");
        return ResponseEntity.ok(ApiResponse.success(payment, "PayOS payment link created successfully"));
    }
}

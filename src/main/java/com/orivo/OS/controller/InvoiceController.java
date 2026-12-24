package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.InvoiceStatsResponse;
import com.orivo.OS.dto.response.PayOsPaymentResponse;
import com.orivo.OS.service.InvoiceService;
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

    /**
     * Reports the SWIFT transfer of an invoice of a GLOBAL project ("I have transferred", US-132).
     *
     * @param id the invoice ID
     * @return the invoice, now waiting for confirmation, wrapped in ApiResponse
     */
    @PostMapping("/{id}/transfer-report")
    @PreAuthorize("@resourceAccess.isInvoiceOwner(#id, authentication)")
    public ResponseEntity<ApiResponse<InvoiceResponse>> reportTransfer(@PathVariable UUID id) {
        log.info("reportTransfer - start");
        InvoiceResponse invoice = invoiceService.reportTransfer(id);
        log.info("reportTransfer - end");
        return ResponseEntity.ok(ApiResponse.success(invoice, "Transfer reported successfully"));
    }
}

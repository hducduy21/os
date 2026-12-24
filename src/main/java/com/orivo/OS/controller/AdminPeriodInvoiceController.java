package com.orivo.OS.controller;

import com.orivo.OS.dto.request.PeriodInvoiceRequest;
import com.orivo.OS.dto.request.VoidInvoiceRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.PeriodInvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST controller for the period invoices of continuous projects (US-140, SD-epic-17 §4).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
public class AdminPeriodInvoiceController {

    private final PeriodInvoiceService periodInvoiceService;
    private final InvoiceService invoiceService;

    /**
     * Issues an invoice for the story points delivered in a period. A repeated {@code requestId} returns the invoice
     * created first.
     *
     * @param id             the project ID
     * @param request        period, points, note and request id
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the invoice wrapped in ApiResponse
     */
    @PostMapping("/projects/{id}/period-invoices")
    public ResponseEntity<ApiResponse<InvoiceResponse>> createPeriodInvoice(
            @PathVariable UUID id,
            @RequestBody PeriodInvoiceRequest request,
            Authentication authentication) {
        log.info("createPeriodInvoice - start: project={}", id);
        UUID invoiceId = periodInvoiceService.create(id, adminIdOf(authentication), request);
        InvoiceResponse invoice = invoiceService.getInvoiceById(invoiceId);
        log.info("createPeriodInvoice - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(invoice, "Period invoice issued successfully"));
    }

    /**
     * Voids an unpaid period invoice. The reason is shown to the customer.
     *
     * @param id             the invoice ID
     * @param request        the reason (trimmed, 1..1000 characters)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the cancelled invoice wrapped in ApiResponse
     */
    @PostMapping("/invoices/{id}/void")
    public ResponseEntity<ApiResponse<InvoiceResponse>> voidInvoice(
            @PathVariable UUID id,
            @Valid @RequestBody VoidInvoiceRequest request,
            Authentication authentication) {
        log.info("voidInvoice - start: invoice={}", id);
        periodInvoiceService.voidInvoice(id, adminIdOf(authentication), request.getReason());
        InvoiceResponse invoice = invoiceService.getInvoiceById(id);
        log.info("voidInvoice - end: invoice={}", id);
        return ResponseEntity.ok(ApiResponse.success(invoice, "Invoice voided successfully"));
    }

    private static UUID adminIdOf(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return admin.getId();
    }
}

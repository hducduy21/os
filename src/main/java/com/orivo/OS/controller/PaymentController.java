package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST controller for payment gateway webhook callbacks. Unlike {@link InvoiceController},
 * these endpoints are called by the gateway itself and must remain publicly reachable.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/payments/payos")
@RequiredArgsConstructor
@Slf4j
public class PaymentController {

    private final InvoiceService invoiceService;

    /**
     * Receives and processes PayOS webhook callbacks for payment confirmation.
     *
     * @param payload the raw webhook payload as sent by PayOS
     * @return an empty success response acknowledging receipt
     */
    @PostMapping("/webhook")
    public ResponseEntity<ApiResponse<Void>> handleWebhook(@RequestBody Map<String, Object> payload) {
        log.info("handleWebhook - start");
        invoiceService.handlePayosWebhook(payload);
        log.info("handleWebhook - end");
        return ResponseEntity.ok(ApiResponse.success(null, "Webhook received"));
    }
}

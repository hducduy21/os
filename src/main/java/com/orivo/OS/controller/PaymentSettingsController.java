package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.SwiftSettingsResponse;
import com.orivo.OS.service.SwiftSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payment details any signed-in user may read (US-130).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/payment-settings")
@RequiredArgsConstructor
@Slf4j
public class PaymentSettingsController {

    private final SwiftSettingsService swiftSettingsService;

    /**
     * Returns the bank details for an international transfer.
     *
     * @return the details, or {@code configured=false}, wrapped in ApiResponse
     */
    @GetMapping("/swift")
    public ResponseEntity<ApiResponse<SwiftSettingsResponse>> getSwiftSettings() {
        log.info("getSwiftSettings - start");
        SwiftSettingsResponse response = swiftSettingsService.getForUser();
        log.info("getSwiftSettings - end");
        return ResponseEntity.ok(ApiResponse.success(response, "SWIFT payment details retrieved successfully"));
    }
}

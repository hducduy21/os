package com.orivo.OS.controller;

import com.orivo.OS.dto.request.SwiftSettingsRequest;
import com.orivo.OS.dto.response.AdminSwiftSettingsResponse;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.SwiftSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin maintenance of payment details (US-130). {@code /api/admin/**} requires role ADMIN (SecurityConfig).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin/payment-settings")
@RequiredArgsConstructor
@Slf4j
public class AdminPaymentSettingsController {

    private final SwiftSettingsService swiftSettingsService;

    /**
     * Returns the bank details with who saved them and when.
     *
     * @return the details, or {@code configured=false}, wrapped in ApiResponse
     */
    @GetMapping("/swift")
    public ResponseEntity<ApiResponse<AdminSwiftSettingsResponse>> getSwiftSettings() {
        log.info("getSwiftSettings - start");
        AdminSwiftSettingsResponse response = swiftSettingsService.getForAdmin();
        log.info("getSwiftSettings - end");
        return ResponseEntity.ok(ApiResponse.success(response, "SWIFT payment details retrieved successfully"));
    }

    /**
     * Replaces the bank details.
     *
     * @param request        all values; an absent optional field is cleared
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return the saved details wrapped in ApiResponse
     */
    @PutMapping("/swift")
    public ResponseEntity<ApiResponse<AdminSwiftSettingsResponse>> saveSwiftSettings(
            @Valid @RequestBody SwiftSettingsRequest request,
            Authentication authentication) {
        log.info("saveSwiftSettings - start");
        if (authentication == null || !(authentication.getPrincipal() instanceof User admin)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        AdminSwiftSettingsResponse response = swiftSettingsService.save(request, admin.getId());
        log.info("saveSwiftSettings - end");
        return ResponseEntity.ok(ApiResponse.success(response, "SWIFT payment details saved successfully"));
    }
}

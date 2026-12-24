package com.orivo.OS.service;

import com.orivo.OS.dto.request.SwiftSettingsRequest;
import com.orivo.OS.dto.response.AdminSwiftSettingsResponse;
import com.orivo.OS.dto.response.SwiftSettingsResponse;

import java.util.UUID;

/**
 * Bank details for international transfers (US-130, SD-epic-15). Always read live, never cached.
 *
 * @author Claude Code
 */
public interface SwiftSettingsService {

    /**
     * Returns the details for a signed-in user.
     *
     * @return the details, or {@code configured=false}
     */
    SwiftSettingsResponse getForUser();

    /**
     * Returns the details with who saved them and when.
     *
     * @return the details, or {@code configured=false}
     */
    AdminSwiftSettingsResponse getForAdmin();

    /**
     * Replaces all details.
     *
     * @param request the validated, normalized values
     * @param adminId the acting admin
     * @return the saved details
     */
    AdminSwiftSettingsResponse save(SwiftSettingsRequest request, UUID adminId);
}

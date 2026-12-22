package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectInviteClaimResponse;

import java.util.UUID;

/**
 * Activation of a shared project lead by a customer (US-105, SD-epic-10 §4.3).
 *
 * @author Claude Code
 */
public interface ProjectLeadClaimService {

    /**
     * Turns the lead of a share token into a real project of the customer, exactly once. A repeated call by the same
     * customer returns the same project, also after the link expired.
     *
     * @param token      the share token; may be null
     * @param customerId the signed-in customer
     * @return the project id and whether it was created now
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_INVITE_NOT_AVAILABLE},
     *                                             {@code PROJECT_LEAD_ALREADY_CLAIMED} (another customer) or
     *                                             {@code PROJECT_INVITE_EXPIRED}
     */
    ProjectInviteClaimResponse claim(String token, UUID customerId);
}

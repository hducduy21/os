package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ProjectLeadLinkState;

import java.time.Instant;

/**
 * Share link of a project lead (SD-epic-10 §6.1). {@code toString} hides the URL: it is a working credential.
 *
 * @param state     the computed link state
 * @param url       the share URL for ACTIVE and EXPIRED links, else null
 * @param expiresAt when the link expires; null without a link
 * @author Claude Code
 */
public record ProjectLeadLinkResponse(ProjectLeadLinkState state, String url, Instant expiresAt) {

    /**
     * Returns the state and expiry only.
     *
     * @return a log-safe description
     */
    @Override
    public String toString() {
        return "ProjectLeadLinkResponse[state=" + state + ", expiresAt=" + expiresAt + "]";
    }
}

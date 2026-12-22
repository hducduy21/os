package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectInviteView;

import java.util.UUID;

/**
 * Public view of a shared project lead (US-103, SD-epic-10 §4.1, §6.2).
 *
 * @author Claude Code
 */
public interface ProjectInviteService {

    /**
     * Returns the public view of a share token. Order: rate limit, 404 {@code PROJECT_INVITE_NOT_AVAILABLE} (bad token,
     * unknown, revoked or cancelled, always the same error), claimed, 410 {@code PROJECT_INVITE_EXPIRED}, open.
     *
     * @param token    the share token; may be null
     * @param clientIp the client address used for the rate limit
     * @param viewerId the signed-in user, or null for an anonymous visitor
     * @return the view
     */
    ProjectInviteView view(String token, String clientIp, UUID viewerId);
}

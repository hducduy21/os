package com.orivo.OS.dto.response;

import java.time.Instant;
import java.util.UUID;

/**
 * Public view of a share link (US-103, SD-epic-10 §6.2).
 *
 * @param state     {@code OPEN} or {@code CLAIMED}
 * @param expiresAt when the link expires; only when open
 * @param projectId the created project; only when claimed and the viewer is the user who activated it
 * @param project   the requirement data; only when open
 * @author Claude Code
 */
public record ProjectInviteView(State state, Instant expiresAt, UUID projectId, ProjectInviteProject project) {

    /** Public state of the shared project. */
    public enum State {
        /** Can be activated. */
        OPEN,
        /** Already activated by a customer. */
        CLAIMED
    }
}

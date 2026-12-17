package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Number of unread in-app notifications of the current user ({@code GET /api/notifications/unread-count},
 * US-45, SD-epic-5 §6).
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationUnreadCountResponse {

    /** Unread notifications of the principal. */
    private long count;
}

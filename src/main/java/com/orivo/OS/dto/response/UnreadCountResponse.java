package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Pushed via WebSocket to notify a user that the unread message count has changed.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnreadCountResponse {

    private UUID channelId;
    private long unreadCount;
}

package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ChannelType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Response payload representing a chat channel and its metadata.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatChannelResponse {

    private java.util.UUID id;
    private String name;
    private ChannelType type;
    private java.util.UUID projectId;
    private Instant createdAt;
    private Instant lastMessageAt;
    private long unreadCount;
}

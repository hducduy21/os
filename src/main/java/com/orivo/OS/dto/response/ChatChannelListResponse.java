package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Grouped channel list returned by {@code GET /api/chat/channels}.
 * PROJECT and SUPPORT channels are separated and each group is sorted
 * by most-recent message descending.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatChannelListResponse {

    private List<ChatChannelResponse> projectChannels;
    private List<ChatChannelResponse> supportChannels;
}

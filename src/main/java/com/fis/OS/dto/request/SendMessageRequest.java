package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for sending a chat message via REST or WebSocket.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SendMessageRequest {

    private String content;
}

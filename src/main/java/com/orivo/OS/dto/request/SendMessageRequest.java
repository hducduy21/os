package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for sending a chat message via REST or WebSocket.
 *
 * <p>Content is required, not blank and at most {@value ValidationRules#LONG_TEXT_MAX} characters (US-10,
 * SD-epic-1 §9). The annotations apply to the REST body ({@code @Valid}); the STOMP path bypasses
 * {@code @Valid}, so {@code ChatServiceImpl.sendMessage} enforces the same rule.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SendMessageRequest {

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.LONG_TEXT_MAX, message = ValidationRules.MAX_5000)
    private String content;
}

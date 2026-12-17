package com.orivo.OS.controller;

import com.orivo.OS.dto.request.SendMessageRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ChatChannelListResponse;
import com.orivo.OS.dto.response.ChatChannelResponse;
import com.orivo.OS.dto.response.ChatMessageResponse;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.service.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.support.MethodArgumentTypeMismatchException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * REST and WebSocket controller for the real-time chat feature.
 *
 * <p>REST endpoints require a valid JWT Bearer token.
 * WebSocket messages require a valid JWT sent in the STOMP CONNECT {@code Authorization} header.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
@Slf4j
public class ChatController {

    private final ChatService chatService;

    /**
     * Returns all channels the authenticated user is a member of.
     *
     * @return list of channel responses
     */
    @GetMapping("/channels")
    public ResponseEntity<ApiResponse<ChatChannelListResponse>> getMyChannels() {
        log.info("getMyChannels - start");
        ChatChannelListResponse channels = chatService.getMyChannels();
        log.info("getMyChannels - end");
        return ResponseEntity.ok(ApiResponse.success(channels, "Channels retrieved successfully"));
    }

    /**
     * Returns paginated messages for a channel (newest first).
     *
     * @param id   the channel ID
     * @param page zero-based page index (default 0)
     * @param size messages per page (default 50)
     * @return list of message responses
     */
    @GetMapping("/channels/{id}/messages")
    @PreAuthorize("@resourceAccess.isChannelMember(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ChatMessageResponse>>> getMessages(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        log.info("getMessages - start");
        List<ChatMessageResponse> messages = chatService.getChannelMessages(id, page, size);
        log.info("getMessages - end");
        return ResponseEntity.ok(ApiResponse.success(messages, "Messages retrieved successfully"));
    }

    /**
     * REST fallback for sending a message to a channel. Blank or over-long content -> 400
     * {@code VALIDATION_ERROR} with {@code data.fieldErrors.content}.
     *
     * @param id      the channel ID
     * @param request message payload
     * @param principal the authenticated user
     * @return the persisted message response
     */
    @PostMapping("/channels/{id}/messages")
    @PreAuthorize("@resourceAccess.isChannelMember(#id, authentication)")
    public ResponseEntity<ApiResponse<ChatMessageResponse>> sendMessage(
            @PathVariable UUID id,
            @RequestBody @Valid SendMessageRequest request,
            Principal principal) {
        log.info("sendMessage (REST) - start");
        ChatMessageResponse response = chatService.sendMessage(id, request.getContent(), principal.getName());
        log.info("sendMessage (REST) - end");
        return ResponseEntity.ok(ApiResponse.success(response, "Message sent successfully"));
    }

    /**
     * Marks all messages in a channel as read for the authenticated user.
     * Sets {@code lastReadAt} to now and pushes an unread-count-zero update via WebSocket.
     *
     * @param id the channel ID
     * @return 200 OK
     */
    @PostMapping("/channels/{id}/read")
    @PreAuthorize("@resourceAccess.isChannelMember(#id, authentication)")
    public ResponseEntity<ApiResponse<Void>> markAsRead(@PathVariable UUID id) {
        log.info("markAsRead - start");
        chatService.markAsRead(id);
        log.info("markAsRead - end");
        return ResponseEntity.ok(ApiResponse.success(null, "Marked as read"));
    }

    /**
     * WebSocket handler for real-time message delivery.
     * Client publishes to {@code /app/chat/{channelId}}.
     * The message is persisted and broadcast to {@code /topic/channel/{channelId}}.
     * {@code @Valid} does not apply here; content rules are enforced by {@link ChatService#sendMessage}
     * (an invalid frame is rejected and nothing is stored or broadcast).
     *
     * @param channelId      the target channel ID
     * @param request        the message payload
     * @param headerAccessor STOMP header accessor providing the authenticated principal
     */
    @MessageMapping("/chat/{channelId}")
    public void handleWebSocketMessage(
            @DestinationVariable UUID channelId,
            SendMessageRequest request,
            SimpMessageHeaderAccessor headerAccessor) {
        log.info("handleWebSocketMessage - start");
        String senderEmail = headerAccessor.getUser().getName();
        chatService.sendMessage(channelId, request.getContent(), senderEmail);
        log.info("handleWebSocketMessage - end");
    }

    /**
     * BUG-047: expected rejections of a STOMP chat frame (blank or over-long content, non-member,
     * unknown channel, any other {@link AppException}; unreadable payload or non-UUID channel id) are
     * logged at WARN without a stack trace instead of Spring's ERROR "Unhandled exception from message
     * handler method". Nothing is stored or broadcast and, by design (SD default, user decision
     * 2026-12-11), no ERROR frame is sent: the method returns nothing. Unexpected exceptions are not
     * handled here and keep Spring's ERROR log. Only codes / field names are logged, never the content.
     *
     * @param ex             the rejection
     * @param headerAccessor STOMP header accessor of the rejected frame
     */
    @MessageExceptionHandler({AppException.class, MessageConversionException.class,
            MethodArgumentTypeMismatchException.class})
    public void handleWebSocketRejection(Exception ex, SimpMessageHeaderAccessor headerAccessor) {
        String destination = headerAccessor.getDestination();
        if (ex instanceof FieldValidationException fve) {
            log.warn("handleWebSocketMessage - rejected: {} fields={} (destination={})",
                    fve.getErrorCode(), fve.getFieldErrors().keySet(), destination);
        } else if (ex instanceof AppException ae) {
            log.warn("handleWebSocketMessage - rejected: {} (destination={})", ae.getErrorCode(), destination);
        } else {
            log.warn("handleWebSocketMessage - rejected: unreadable frame {} (destination={})",
                    ex.getClass().getSimpleName(), destination);
        }
    }
}

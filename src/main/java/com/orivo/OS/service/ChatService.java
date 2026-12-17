package com.orivo.OS.service;

import com.orivo.OS.dto.response.ChatChannelListResponse;
import com.orivo.OS.dto.response.ChatChannelResponse;
import com.orivo.OS.dto.response.ChatMessageResponse;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;

import java.util.List;
import java.util.UUID;

/**
 * Service for managing chat channels and real-time messaging.
 *
 * @author Claude Code
 */
public interface ChatService {

    /** Creates the permanent Support channel for a newly registered customer. */
    void createSupportChannel(User user);

    /** Creates a Project channel when a project is created and adds all admins. */
    void createProjectChannel(Project project);

    /** Returns channels grouped into PROJECT and SUPPORT, each sorted by most-recent message. */
    ChatChannelListResponse getMyChannels();

    /**
     * Returns paginated messages for a channel (newest first).
     * Throws {@code FORBIDDEN_ACCESS} if the caller is not a member.
     */
    List<ChatMessageResponse> getChannelMessages(UUID channelId, int page, int size);

    /**
     * Persists a message and broadcasts it to the channel's WebSocket topic.
     * Also pushes updated unread counts to all other channel members.
     * Throws {@code FORBIDDEN_ACCESS} if {@code senderEmail} is not a member.
     */
    ChatMessageResponse sendMessage(UUID channelId, String content, String senderEmail);

    /**
     * Marks all messages in the channel as read for the current user.
     * Pushes an unread-count-zero update to the caller via WebSocket.
     */
    void markAsRead(UUID channelId);
}

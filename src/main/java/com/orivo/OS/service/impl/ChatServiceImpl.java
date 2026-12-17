package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.dto.response.ChatChannelListResponse;
import com.orivo.OS.dto.response.ChatChannelResponse;
import com.orivo.OS.dto.response.ChatMessageResponse;
import com.orivo.OS.dto.response.UnreadCountResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.entity.Project;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.ChatChannelNames;
import com.orivo.OS.service.ChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Implementation of {@link ChatService} for real-time channel messaging.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChatServiceImpl implements ChatService {

    private final ChatChannelRepository channelRepository;
    private final ChatChannelMemberRepository memberRepository;
    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * Creates a Support channel for a newly registered customer and adds all existing admins.
     *
     * @param user the newly registered customer
     */
    @Override
    @Transactional
    public void createSupportChannel(User user) {
        log.info("createSupportChannel - start");
        ChatChannel channel = channelRepository.save(ChatChannel.builder()
                .name("Support")
                .type(ChannelType.SUPPORT)
                .build());
        addMember(channel, user);
        userRepository.findByRole(Role.ADMIN).forEach(admin -> addMember(channel, admin));
        log.info("createSupportChannel - end");
    }

    /**
     * Creates a Project channel for the given project and adds the customer and all admins.
     *
     * @param project the newly created project
     */
    @Override
    @Transactional
    public void createProjectChannel(Project project) {
        log.info("createProjectChannel - start");
        ChatChannel channel = channelRepository.save(ChatChannel.builder()
                .name(ChatChannelNames.forProject(project.getName()))
                .type(ChannelType.PROJECT)
                .project(project)
                .build());
        addMember(channel, project.getCustomer());
        userRepository.findByRole(Role.ADMIN).forEach(admin -> addMember(channel, admin));
        log.info("createProjectChannel - end");
    }

    /**
     * Returns all channels the currently authenticated user is a member of.
     * For CUSTOMER accounts that pre-date this feature, a Support channel is created
     * on first call so the channel list is never permanently empty.
     *
     * @return list of channel responses ordered by creation date descending
     */
    @Override
    @Transactional
    public ChatChannelListResponse getMyChannels() {
        log.info("getMyChannels - start");
        User user = getCurrentUser();
        if (user.getRole() == Role.CUSTOMER
                && !channelRepository.existsByTypeAndMembersUser(ChannelType.SUPPORT, user)) {
            createSupportChannel(user);
        }
        backfillProjectChannels(user);

        Comparator<ChatChannelResponse> byLastMessage = Comparator.comparing(
                ChatChannelResponse::getLastMessageAt,
                Comparator.nullsLast(Comparator.reverseOrder()));

        List<ChatChannelResponse> all = channelRepository
                .findByMembersUserOrderByCreatedAtDesc(user)
                .stream()
                .map(ch -> toChannelResponse(ch, user))
                .toList();

        List<ChatChannelResponse> projectChannels = all.stream()
                .filter(ch -> ch.getType() == ChannelType.PROJECT)
                .sorted(byLastMessage)
                .toList();
        List<ChatChannelResponse> supportChannels = all.stream()
                .filter(ch -> ch.getType() == ChannelType.SUPPORT)
                .sorted(byLastMessage)
                .toList();

        log.info("getMyChannels - end");
        return ChatChannelListResponse.builder()
                .projectChannels(projectChannels)
                .supportChannels(supportChannels)
                .build();
    }

    /**
     * Returns a paginated list of messages for the given channel (newest first).
     *
     * @param channelId the channel ID
     * @param page      zero-based page index
     * @param size      number of messages per page
     * @return list of message responses
     */
    @Override
    public List<ChatMessageResponse> getChannelMessages(UUID channelId, int page, int size) {
        log.info("getChannelMessages - start");
        ChatChannel channel = findChannel(channelId);
        List<ChatMessageResponse> result = messageRepository
                .findByChannelOrderByCreatedAtDesc(channel, PageRequest.of(page, size))
                .stream()
                .map(this::toMessageResponse)
                .toList();
        log.info("getChannelMessages - end");
        return result;
    }

    /**
     * Saves a message, broadcasts it to {@code /topic/channel/{channelId}},
     * and pushes updated unread counts to all channel members except the sender.
     *
     * <p>Content must not be blank and at most {@value ValidationRules#LONG_TEXT_MAX} characters (US-10). It is
     * checked here, before anything is loaded or saved, because the STOMP path bypasses {@code @Valid}.
     *
     * @param channelId   the target channel ID
     * @param content     message text
     * @param senderEmail email of the sender (resolved from JWT principal)
     * @return the persisted message response
     * @throws FieldValidationException 400 {@code VALIDATION_ERROR} ({@code fieldErrors.content}) when the
     *                                  content is null, blank or longer than 5000 characters
     */
    @Override
    @Transactional
    public ChatMessageResponse sendMessage(UUID channelId, String content, String senderEmail) {
        log.info("sendMessage - start");
        validateContent(content);
        User sender = userRepository.findByEmail(senderEmail)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        ChatChannel channel = findChannel(channelId);
        if (!memberRepository.existsByChannelAndUser(channel, sender)) {
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ChatMessage message = messageRepository.save(ChatMessage.builder()
                .channel(channel)
                .sender(sender)
                .content(content)
                .build());
        ChatMessageResponse response = toMessageResponse(message);
        messagingTemplate.convertAndSend("/topic/channel/" + channelId, response);
        pushUnreadCountToMembers(channel, sender);
        log.info("sendMessage - end");
        return response;
    }

    /**
     * Updates {@code lastReadAt} for the current user in the given channel to now,
     * then pushes an unread-count-zero update to the user via WebSocket.
     *
     * @param channelId the channel to mark as read
     */
    @Override
    @Transactional
    public void markAsRead(UUID channelId) {
        log.info("markAsRead - start");
        User user = getCurrentUser();
        ChatChannel channel = findChannel(channelId);
        ChatChannelMember membership = memberRepository.findByChannelAndUser(channel, user)
                .orElseThrow(() -> new AppException(ErrorCode.FORBIDDEN_ACCESS));
        membership.setLastReadAt(AppTime.nowUtc());
        memberRepository.save(membership);
        messagingTemplate.convertAndSendToUser(
                user.getEmail(),
                "/queue/unread",
                UnreadCountResponse.builder().channelId(channelId).unreadCount(0).build());
        log.info("markAsRead - end");
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /** Same rule as {@code SendMessageRequest.content}: required, not blank, at most 5000 characters. */
    private void validateContent(String content) {
        if (content == null || content.isBlank()) {
            throw new FieldValidationException("content", ValidationRules.REQUIRED);
        }
        if (content.length() > ValidationRules.LONG_TEXT_MAX) {
            throw new FieldValidationException("content", ValidationRules.MAX_5000);
        }
    }

    /** Creates PROJECT channels for any existing projects that don't have one yet. */
    private void backfillProjectChannels(User user) {
        List<Project> projects = user.getRole() == Role.CUSTOMER
                ? projectRepository.findByCustomerOrderByCreatedAtDesc(user)
                : projectRepository.findAll();
        projects.stream()
                .filter(p -> !channelRepository.existsByTypeAndProject(ChannelType.PROJECT, p))
                .forEach(this::createProjectChannel);
    }

    private void addMember(ChatChannel channel, User user) {
        if (!memberRepository.existsByChannelAndUser(channel, user)) {
            memberRepository.save(ChatChannelMember.builder()
                    .channel(channel)
                    .user(user)
                    .build());
        }
    }

    private ChatChannel findChannel(UUID channelId) {
        return channelRepository.findById(channelId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANNEL_NOT_FOUND));
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    private ChatChannelResponse toChannelResponse(ChatChannel channel, User viewer) {
        String displayName = resolveChannelName(channel, viewer);
        LocalDateTime lastMessageAt = messageRepository
                .findTopByChannelOrderByCreatedAtDesc(channel)
                .map(ChatMessage::getCreatedAt)
                .orElse(null);
        long unreadCount = memberRepository.findByChannelAndUser(channel, viewer)
                .map(m -> m.getLastReadAt() == null
                        ? messageRepository.countByChannel(channel)
                        : messageRepository.countByChannelAndCreatedAtAfter(channel, m.getLastReadAt()))
                .orElse(0L);
        return ChatChannelResponse.builder()
                .id(channel.getId())
                .name(displayName)
                .type(channel.getType())
                .projectId(channel.getProject() != null ? channel.getProject().getId() : null)
                .createdAt(AppTime.toInstant(channel.getCreatedAt()))
                .lastMessageAt(AppTime.toInstant(lastMessageAt))
                .unreadCount(unreadCount)
                .build();
    }

    /** Pushes updated unread counts to all channel members except the sender. */
    private void pushUnreadCountToMembers(ChatChannel channel, User sender) {
        memberRepository.findByChannel(channel).stream()
                .filter(m -> !m.getUser().getId().equals(sender.getId()))
                .forEach(m -> {
                    long count = m.getLastReadAt() == null
                            ? messageRepository.countByChannel(channel)
                            : messageRepository.countByChannelAndCreatedAtAfter(channel, m.getLastReadAt());
                    messagingTemplate.convertAndSendToUser(
                            m.getUser().getEmail(),
                            "/queue/unread",
                            UnreadCountResponse.builder()
                                    .channelId(channel.getId())
                                    .unreadCount(count)
                                    .build());
                });
    }

    /** Returns the channel name as seen by the given viewer.
     *  SUPPORT channels show "Orivo support" to customers and "SP-{customerName}" to admins. */
    private String resolveChannelName(ChatChannel channel, User viewer) {
        if (channel.getType() != ChannelType.SUPPORT) {
            return channel.getName();
        }
        if (viewer.getRole() == Role.CUSTOMER) {
            return "Orivo support";
        }
        return channel.getMembers().stream()
                .map(ChatChannelMember::getUser)
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .findFirst()
                .map(customer -> "SP-" + customer.getFullName())
                .orElse(channel.getName());
    }

    private ChatMessageResponse toMessageResponse(ChatMessage message) {
        return ChatMessageResponse.builder()
                .id(message.getId())
                .channelId(message.getChannel().getId())
                .senderId(message.getSender().getId())
                .senderName(message.getSender().getFullName())
                .senderRole(message.getSender().getRole().name())
                .content(message.getContent())
                .createdAt(AppTime.toInstant(message.getCreatedAt()))
                .build();
    }
}

package com.orivo.OS.service.impl;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.entity.ChatMessage;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.ChatMessageRepository;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChatUnreadEmailRenderer;
import com.orivo.OS.service.ChatUnreadEmailTx;
import com.orivo.OS.service.EffectiveNotificationPreferences;
import com.orivo.OS.service.NotificationPreferencePolicy;
import com.orivo.OS.service.RenderedEmail;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Default {@link ChatUnreadEmailTx} (US-58-BE-1, SD-epic-5 §14.2-14.3). Pending messages of a member = messages of
 * other senders with {@code created_at > greatest(last_read_at, coalesce(last_emailed_at, joined_at))}. Every
 * processed window ends with {@code last_emailed_at = newest pending created_at}, so a message is covered once;
 * the unique {@code (recipient_user_id, dedup_key)} with {@code CHAT:{channelId}:{newestMessageId}} is the safety
 * net. Logs ids only, never addresses or content.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatUnreadEmailTxImpl implements ChatUnreadEmailTx {

    static final String DEDUP_PREFIX = "CHAT:";

    private final ChatChannelMemberRepository memberRepository;
    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final EmailOutboxRepository emailOutboxRepository;
    private final NotificationPreferencePolicy preferencePolicy;
    private final MailDeliveryGate mailGate;
    private final ChatUnreadEmailRenderer renderer;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome process(UUID memberId, LocalDateTime now, Duration delay) {
        log.debug("process - start: member={}", memberId);
        Optional<ChatChannelMember> locked = memberRepository.lockForChatEmail(memberId);
        if (locked.isEmpty()) {
            return Outcome.SKIPPED_LOCKED;
        }
        ChatChannelMember member = locked.get();
        UUID channelId = member.getChannel().getId();
        UUID userId = member.getUser().getId();
        LocalDateTime watermark = watermarkOf(member);

        LocalDateTime oldest = messageRepository.findOldestPendingForEmail(channelId, userId, watermark, now);
        if (oldest == null) {
            return Outcome.NOTHING_PENDING;
        }
        if (oldest.isAfter(now.minus(delay))) {
            return Outcome.WINDOW_OPEN;
        }
        long total = messageRepository.countPendingForEmail(channelId, userId, watermark, now);
        List<ChatMessage> newest = messageRepository.findNewestPendingForEmail(channelId, userId, watermark, now,
                PageRequest.of(0, ChatUnreadEmailRenderer.MAX_SHOWN));
        if (newest.isEmpty()) {
            return Outcome.NOTHING_PENDING;
        }
        ChatMessage newestMessage = newest.get(0);

        Outcome outcome = enqueueIfEligible(member, userId, total, newest, newestMessage);
        memberRepository.updateLastEmailedAt(memberId, newestMessage.getCreatedAt());
        log.info("process - end: member={} channel={} user={} pending={} outcome={}", memberId, channelId, userId,
                total, outcome);
        return outcome;
    }

    /**
     * Watermark of a member: {@code greatest(last_read_at, coalesce(last_emailed_at, joined_at))}.
     *
     * @param member the member row
     * @return the exclusive lower bound of pending messages
     */
    static LocalDateTime watermarkOf(ChatChannelMember member) {
        LocalDateTime emailed = member.getLastEmailedAt() != null ? member.getLastEmailedAt() : member.getJoinedAt();
        LocalDateTime read = member.getLastReadAt();
        if (read == null) {
            return emailed;
        }
        if (emailed == null) {
            return read;
        }
        return read.isAfter(emailed) ? read : emailed;
    }

    /**
     * Dedup key of one window: {@code CHAT:{channelId}:{newestMessageId}}.
     *
     * @param channelId       the channel id
     * @param newestMessageId the newest pending message id
     * @return the key
     */
    static String dedupKey(UUID channelId, UUID newestMessageId) {
        return DEDUP_PREFIX + channelId + ":" + newestMessageId;
    }

    private Outcome enqueueIfEligible(ChatChannelMember member, UUID userId, long total, List<ChatMessage> newest,
                                      ChatMessage newestMessage) {
        if (!mailGate.isEnabled()) {
            return Outcome.SKIPPED_NOT_ELIGIBLE;
        }
        Optional<User> recipient = userRepository.findById(userId);
        if (recipient.isEmpty() || recipient.get().getStatus() != UserStatus.ACTIVE
                || recipient.get().getEmail() == null || recipient.get().getEmail().isBlank()) {
            return Outcome.SKIPPED_NOT_ELIGIBLE;
        }
        EffectiveNotificationPreferences prefs = preferencePolicy.of(userId);
        if (!prefs.teamMessagesEmail()) {
            return Outcome.SKIPPED_NOT_ELIGIBLE;
        }
        ChatChannel channel = member.getChannel();
        String dedupKey = dedupKey(channel.getId(), newestMessage.getId());
        if (emailOutboxRepository.existsByRecipientUserIdAndDedupKey(userId, dedupKey)) {
            return Outcome.DUPLICATE;
        }
        User user = recipient.get();
        boolean project = channel.getType() == ChannelType.PROJECT && channel.getProject() != null;
        RenderedEmail email = renderer.render(new ChatUnreadEmailRenderer.Request(
                prefs.language(),
                user.getRole() == Role.ADMIN ? NotificationAudience.ADMINS : NotificationAudience.OWNER,
                user.getFullName(),
                channel.getId(),
                channel.getType(),
                project ? channel.getProject().getName() : null,
                project ? channel.getProject().getCode() : null,
                total,
                newest.stream().map(ChatUnreadEmailTxImpl::toMessage).toList()));
        emailOutboxRepository.saveAndFlush(EmailOutbox.builder()
                .recipientUserId(userId)
                .toEmail(user.getEmail().trim())
                .language(prefs.language().code())
                .notificationType(ChatUnreadEmailRenderer.NOTIFICATION_TYPE)
                .dedupKey(dedupKey)
                .projectId(project ? channel.getProject().getId() : null)
                .chatChannelId(channel.getId())
                .subject(email.subject())
                .bodyText(email.bodyText())
                .bodyHtml(email.bodyHtml())
                .build());
        return Outcome.QUEUED;
    }

    private static ChatUnreadEmailRenderer.Message toMessage(ChatMessage message) {
        User sender = message.getSender();
        return new ChatUnreadEmailRenderer.Message(message.getId(), sender == null ? null : sender.getFullName(),
                sender != null && sender.getRole() == Role.ADMIN, message.getCreatedAt(), message.getContent());
    }
}

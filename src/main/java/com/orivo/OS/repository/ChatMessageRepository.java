package com.orivo.OS.repository;

import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link ChatMessage} entities.
 *
 * @author Claude Code
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    Page<ChatMessage> findByChannelOrderByCreatedAtDesc(ChatChannel channel, Pageable pageable);

    /** Returns the most recent message in the given channel, or empty if none. */
    Optional<ChatMessage> findTopByChannelOrderByCreatedAtDesc(ChatChannel channel);

    /** Counts messages in a channel sent after the given timestamp (used for unread count). */
    long countByChannelAndCreatedAtAfter(ChatChannel channel, LocalDateTime after);

    /** Counts all messages in a channel (used when lastReadAt is null). */
    long countByChannel(ChatChannel channel);
}

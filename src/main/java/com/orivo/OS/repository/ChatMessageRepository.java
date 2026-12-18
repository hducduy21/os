package com.orivo.OS.repository;

import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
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

    /**
     * Number of a member's pending messages in a channel (US-58): other senders, created in {@code (after, upTo]}.
     *
     * @param channelId     the channel id
     * @param recipientId   the member's user id (own messages excluded)
     * @param after         exclusive lower bound (watermark)
     * @param upTo          inclusive upper bound
     * @return the count
     */
    @Query("""
            SELECT COUNT(m) FROM ChatMessage m
            WHERE m.channel.id = :channelId AND m.sender.id <> :recipientId
              AND m.createdAt > :after AND m.createdAt <= :upTo
            """)
    long countPendingForEmail(@Param("channelId") UUID channelId, @Param("recipientId") UUID recipientId,
                              @Param("after") LocalDateTime after, @Param("upTo") LocalDateTime upTo);

    /**
     * Oldest creation time of a member's pending messages (US-58), same filter as
     * {@link #countPendingForEmail}.
     *
     * @param channelId   the channel id
     * @param recipientId the member's user id
     * @param after       exclusive lower bound
     * @param upTo        inclusive upper bound
     * @return the oldest time, or null when there is none
     */
    @Query("""
            SELECT MIN(m.createdAt) FROM ChatMessage m
            WHERE m.channel.id = :channelId AND m.sender.id <> :recipientId
              AND m.createdAt > :after AND m.createdAt <= :upTo
            """)
    LocalDateTime findOldestPendingForEmail(@Param("channelId") UUID channelId, @Param("recipientId") UUID recipientId,
                                            @Param("after") LocalDateTime after, @Param("upTo") LocalDateTime upTo);

    /**
     * Newest pending messages first (US-58), senders fetched; page size = how many are shown.
     *
     * @param channelId   the channel id
     * @param recipientId the member's user id
     * @param after       exclusive lower bound
     * @param upTo        inclusive upper bound
     * @param pageable    the page (first page, size = limit)
     * @return newest first
     */
    @Query("""
            SELECT m FROM ChatMessage m JOIN FETCH m.sender
            WHERE m.channel.id = :channelId AND m.sender.id <> :recipientId
              AND m.createdAt > :after AND m.createdAt <= :upTo
            ORDER BY m.createdAt DESC, m.id DESC
            """)
    List<ChatMessage> findNewestPendingForEmail(@Param("channelId") UUID channelId,
                                                @Param("recipientId") UUID recipientId,
                                                @Param("after") LocalDateTime after,
                                                @Param("upTo") LocalDateTime upTo, Pageable pageable);
}

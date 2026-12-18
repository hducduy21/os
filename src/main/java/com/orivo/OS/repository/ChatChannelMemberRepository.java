package com.orivo.OS.repository;

import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link ChatChannelMember} entities.
 *
 * @author Claude Code
 */
public interface ChatChannelMemberRepository extends JpaRepository<ChatChannelMember, UUID> {

    boolean existsByChannelAndUser(ChatChannel channel, User user);

    /** Used by the STOMP interceptor to check membership with only email + channelId. */
    boolean existsByChannelIdAndUserEmail(UUID channelId, String email);

    Optional<ChatChannelMember> findByChannelAndUser(ChatChannel channel, User user);

    /** Returns all members of a channel (used when broadcasting unread count updates). */
    List<ChatChannelMember> findByChannel(ChatChannel channel);

    /**
     * Membership row of a user in a channel (send-time guard of chat emails, US-58).
     *
     * @param channelId the channel id
     * @param userId    the user id
     * @return the member row, or empty when the user is not (or no longer) a member
     */
    Optional<ChatChannelMember> findByChannelIdAndUserId(UUID channelId, UUID userId);

    /**
     * Member ids having at least one pending message older than the cutoff (US-58, SD-epic-5 §14.2-14.3): a message
     * of another sender created after {@code greatest(last_read_at, coalesce(last_emailed_at, joined_at))} and at or
     * before {@code cutoff} (Postgres {@code GREATEST} ignores nulls).
     *
     * @param cutoff now minus the batching delay (UTC wall time)
     * @param limit  maximum number of ids
     * @return member ids
     */
    @Query(value = """
            SELECT m.id FROM chat_channel_members m
            WHERE EXISTS (
                SELECT 1 FROM chat_messages msg
                WHERE msg.channel_id = m.channel_id
                  AND msg.sender_id <> m.user_id
                  AND msg.created_at > GREATEST(m.last_read_at, COALESCE(m.last_emailed_at, m.joined_at))
                  AND msg.created_at <= :cutoff)
            ORDER BY m.id
            LIMIT :limit
            """, nativeQuery = true)
    List<UUID> findChatEmailCandidates(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    /**
     * Locks one member row for the chat email job; {@code SKIP LOCKED}: empty when another job instance holds it.
     * Must run inside a transaction.
     *
     * @param id the member id
     * @return the locked row, or empty when missing or locked elsewhere
     */
    @Query(value = "SELECT * FROM chat_channel_members WHERE id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ChatChannelMember> lockForChatEmail(@Param("id") UUID id);

    /**
     * Advances the chat email watermark of a member (the only writer of {@code last_emailed_at}).
     *
     * @param id            the member id
     * @param lastEmailedAt the new watermark (UTC wall time)
     * @return number of updated rows
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE chat_channel_members SET last_emailed_at = :lastEmailedAt WHERE id = :id",
            nativeQuery = true)
    int updateLastEmailedAt(@Param("id") UUID id, @Param("lastEmailedAt") LocalDateTime lastEmailedAt);
}

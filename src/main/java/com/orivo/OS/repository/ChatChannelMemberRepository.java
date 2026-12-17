package com.orivo.OS.repository;

import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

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
}

package com.fis.OS.repository;

import com.fis.OS.entity.ChatChannel;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.ChannelType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link ChatChannel} entities.
 *
 * @author Claude Code
 */
public interface ChatChannelRepository extends JpaRepository<ChatChannel, UUID> {

    /** Returns all channels where the given user is a member, newest first. */
    List<ChatChannel> findByMembersUserOrderByCreatedAtDesc(User user);

    /** Checks whether a channel of the given type already exists for a member. */
    boolean existsByTypeAndMembersUser(ChannelType type, User user);

    /** Checks whether a PROJECT channel already exists for the given project. */
    boolean existsByTypeAndProject(ChannelType type, Project project);
}

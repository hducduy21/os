package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Join entity mapping a {@link User} to a {@link ChatChannel}.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "chat_channel_members",
        uniqueConstraints = @UniqueConstraint(columnNames = {"channel_id", "user_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatChannelMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", nullable = false)
    private ChatChannel channel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private LocalDateTime joinedAt;

    /** Timestamp of the last message the user has read in this channel; null means never read. */
    @Column(name = "last_read_at")
    private LocalDateTime lastReadAt;

    /**
     * Chat email watermark (064, US-58, UTC): messages up to this time were already emailed or skipped for this
     * member; null = use {@link #joinedAt}. Read-only in JPA: written only by
     * {@code ChatChannelMemberRepository.updateLastEmailedAt}, so a member save (mark read) never overwrites it.
     */
    @Column(name = "last_emailed_at", insertable = false, updatable = false)
    private LocalDateTime lastEmailedAt;

    @PrePersist
    protected void onCreate() {
        joinedAt = AppTime.nowUtc();
    }
}

package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.ChannelType;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A chat channel grouping a set of members (customer + Orivo admins).
 * Two channel types exist: SUPPORT (one per customer) and PROJECT (one per project).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "chat_channels")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatChannel {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelType type;

    /** Only set for PROJECT channels. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    private Project project;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "channel", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ChatChannelMember> members = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}

package com.fis.OS.entity;

import com.fis.OS.service.AppTime;
import com.fis.OS.entity.enums.NotificationKind;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

import java.time.LocalDateTime;

/**
 * In-app notification delivered to a user about project events, payments, or general updates.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationKind kind;

    /** Denormalised project name for quick display without a join. */
    @Column(name = "project_name")
    private String projectName;

    /** Optional project the notification refers to (navigation target); plain id, no join. */
    @Column(name = "project_id")
    private UUID projectId;

    @Column(nullable = false)
    @Builder.Default
    private boolean read = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}

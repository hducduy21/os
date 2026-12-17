package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Audit trail entry recording a significant action performed on a project by a user or system.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_activities")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    /** Short human-readable description of what happened. */
    @Column(nullable = false)
    private String action;

    /** Fields changed by the admin project update, with old and new values; null for every other activity. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "changes")
    private List<ActivityFieldChange> changes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = AppTime.nowUtc();
        }
    }
}

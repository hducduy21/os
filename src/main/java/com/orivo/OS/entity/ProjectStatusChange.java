package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One admin status change of a project (US-123, SD-epic-13 §5). Append-only: rows are inserted, never updated.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_status_changes")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectStatusChange {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", nullable = false, updatable = false, length = 20)
    private ProjectStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, updatable = false, length = 20)
    private ProjectStatus toStatus;

    /** Customer-visible reason; null only for COMPLETED. Never written to logs or activity texts. */
    @Column(name = "reason", updatable = false, length = 1000)
    private String reason;

    /** Admin who made the change (not exposed). */
    @Column(name = "changed_by", nullable = false, updatable = false)
    private UUID changedBy;

    /** UTC wall time. */
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;
}

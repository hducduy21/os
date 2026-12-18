package com.orivo.OS.entity;

import com.orivo.OS.entity.progress.ProgressDocument;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Admin-uploaded progress data of a project (US-62, SD-epic-6 §5.2): one row per project, replaced as a whole.
 * Timestamps are UTC.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_progress")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectProgress {

    /** The project id (PK and FK to projects). */
    @Id
    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "schema_version", nullable = false)
    private Integer schemaVersion;

    /** The normalized progress document. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data", nullable = false)
    private ProgressDocument data;

    /** Size in bytes of the uploaded file. */
    @Column(name = "size_bytes", nullable = false)
    private Integer sizeBytes;

    /** Admin who uploaded the current data (not exposed). */
    @Column(name = "uploaded_by", nullable = false)
    private UUID uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}

package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A file attached to a Change Request at creation (SD-epic-4-change-request §5). The storage key points to the
 * private R2 bucket and is never exposed; files are streamed by the API.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "change_request_attachments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChangeRequestAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "change_request_id", nullable = false, updatable = false)
    private ChangeRequest changeRequest;

    /** Sanitized original file name ({@code FileNames.sanitize}). */
    @Column(name = "name", nullable = false, length = 255)
    private String name;

    /** Detected content type: {@code image/png}, {@code image/jpeg} or {@code application/pdf}. */
    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    /** {@code image} or {@code pdf}, from the detected type. */
    @Column(name = "kind", nullable = false, length = 50)
    private String kind;

    /** Size in bytes. */
    @Column(name = "file_size", nullable = false)
    private Long fileSize;

    /** Private R2 key; never exposed. */
    @Column(name = "storage_key", nullable = false, length = 1000)
    private String storageKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}

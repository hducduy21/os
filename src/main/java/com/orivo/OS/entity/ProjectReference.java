package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A reference file or URL attached to a project, such as a brief document, image, or link.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_references")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectReference {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false)
    private String name;

    /** Type descriptor such as "url", "pdf", or "image". */
    @Column(nullable = false)
    private String kind;

    @Column(name = "file_size")
    private String fileSize;

    @Column(nullable = false)
    private String url;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}

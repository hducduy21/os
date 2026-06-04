package com.fis.OS.entity;

import com.fis.OS.entity.enums.*;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Represents a website development project ordered by a customer.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "projects")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Human-readable unique identifier, e.g. "FIS-2025-0001". */
    @Column(unique = true)
    private String code;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "package_type", nullable = false)
    private PackageType packageType;

    @Enumerated(EnumType.STRING)
    private ProjectDomain domain;

    @Enumerated(EnumType.STRING)
    private ProjectMarket market;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "target_launch")
    private LocalDate targetLaunch;

    private String audience;

    @ElementCollection(targetClass = ProjectFeature.class, fetch = FetchType.EAGER)
    @CollectionTable(name = "project_features", joinColumns = @JoinColumn(name = "project_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "feature")
    @Builder.Default
    private Set<ProjectFeature> features = new HashSet<>();

    /**
     * ISO 3166-1 alpha-2 country codes the site targets, or {@code "INTERNATIONAL"}
     * when the project is not restricted to a specific region.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "project_target_countries", joinColumns = @JoinColumn(name = "project_id"))
    @Column(name = "country", length = 20)
    @Builder.Default
    private Set<String> targetCountries = new HashSet<>();

    /** URL of an existing website the customer wants to use as a reference or inspiration. */
    @Column(name = "inspiration_url", length = 2048)
    private String inspirationUrl;

    /** URL of the customer's current live website, if this is a redesign project. */
    @Column(name = "current_website_url", length = 2048)
    private String currentWebsiteUrl;

    @Enumerated(EnumType.STRING)
    private ProjectComplexity complexity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ProjectStage stage = ProjectStage.REQUIREMENTS;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ProjectStatus status = ProjectStatus.ACTIVE;

    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    @Column(precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal paid = BigDecimal.ZERO;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lead_id")
    private User lead;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

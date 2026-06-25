package com.fis.OS.entity;

import com.fis.OS.entity.enums.*;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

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
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Human-readable unique identifier, e.g. "FIS-2025-0001". */
    @Column(unique = true)
    private String code;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectType type;

    @Column(columnDefinition = "TEXT")
    private String description;

    @ElementCollection(targetClass = ProjectFeature.class, fetch = FetchType.EAGER)
    @CollectionTable(name = "project_features", joinColumns = @JoinColumn(name = "project_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "feature")
    @Builder.Default
    private Set<ProjectFeature> features = new HashSet<>();

    /** URL of the customer's current live website, if this is a redesign project. */
    @Column(name = "current_website_url", length = 2048)
    private String currentWebsiteUrl;

    // ── Entity / legal info ───────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", length = 50)
    private EntityType entityType;

    @Column(name = "entity_name", length = 200)
    private String entityName;

    @Column(name = "entity_phone", length = 20)
    private String entityPhone;

    @Column(name = "entity_email", length = 254)
    private String entityEmail;

    @Column(name = "entity_address", length = 500)
    private String entityAddress;

    @Column(name = "entity_tax_id", length = 50)
    private String entityTaxId;

    @Column(name = "entity_timezone", length = 100)
    private String entityTimezone;

    // ── Timeline & budget ─────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(name = "timeline", length = 20)
    private ProjectTimeline timeline;

    /** Customer's stated budget at project submission. */
    @Column(precision = 12, scale = 2)
    private BigDecimal budget;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_currency", length = 10)
    @Builder.Default
    private BudgetCurrency budgetCurrency = BudgetCurrency.VND;

    // ── Style & detail ────────────────────────────────────────────────────────

    @Column(name = "style_description", columnDefinition = "TEXT")
    private String styleDescription;

    @Column(name = "style_reference_url", length = 2048)
    private String styleReferenceUrl;

    @Column(name = "expected_users", length = 500)
    private String expectedUsers;

    // ── Collab ────────────────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", length = 30)
    private ProjectContractType contractType;

    @Column(name = "nda")
    @Builder.Default
    private Boolean nda = false;

    // ── Design & docs links ───────────────────────────────────────────────────

    /** Link to the design workspace, e.g. a Figma file URL. */
    @Column(name = "design_link", length = 2048)
    private String designLink;

    /** Link to the project documentation, e.g. a Notion or Confluence page URL. */
    @Column(name = "documents_link", length = 2048)
    private String documentsLink;

    /** Link to the source code repository, e.g. a GitHub or GitLab repo URL. */
    @Column(name = "repo_link", length = 2048)
    private String repoLink;

    /** Link to the meeting workspace, e.g. a Google Meet or Zoom room URL. */
    @Column(name = "meeting_link", length = 2048)
    private String meetingLink;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ProjectStage stage = ProjectStage.REQUIREMENTS;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ProjectStatus status = ProjectStatus.ACTIVE;

    /** Final price quoted by admin after reviewing the project. */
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

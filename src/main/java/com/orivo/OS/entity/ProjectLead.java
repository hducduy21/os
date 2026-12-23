package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.service.AppTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A sales lead: the requirement data of a project whose customer has no account yet (SD-epic-10 §5, migration 067).
 * It becomes a real {@link Project} when a customer activates its share link and is then kept as {@code CLAIMED}.
 * Unrelated to {@code Project.lead} (the admin in charge of a project). Timestamps are UTC wall time; no generated
 * {@code toString}, so contact data never reaches a log by accident.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_leads")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectLead {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private ProjectLeadSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectLeadStatus status;

    // ── Contact (admin only) ──────────────────────────────────────────────────

    @Column(name = "contact_name")
    private String contactName;

    /** Normalized (trimmed, lower-case). */
    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    /** Never leaves the admin API. */
    @Column(name = "internal_notes", columnDefinition = "TEXT")
    private String internalNotes;

    // ── Requirement data (same meaning as on Project) ─────────────────────────

    /** Null only for a website lead no admin has edited yet. */
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectType type;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ProjectTimeline timeline;

    @Column(precision = 12, scale = 2)
    private BigDecimal budget;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_currency", nullable = false, length = 10)
    @Builder.Default
    private BudgetCurrency budgetCurrency = BudgetCurrency.VND;

    /** Country of the prospect (074, US-127); a claimed project takes the claimer's country instead. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private CustomerCountry country = CustomerCountry.DEFAULT;

    @Column(name = "current_website_url", length = 2048)
    private String currentWebsiteUrl;

    @Column(name = "style_description", columnDefinition = "TEXT")
    private String styleDescription;

    @Column(name = "style_reference_url", length = 2048)
    private String styleReferenceUrl;

    @Column(name = "expected_users", length = 500)
    private String expectedUsers;

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", length = 30)
    private ProjectContractType contractType;

    @Column(nullable = false)
    private boolean nda;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    @Builder.Default
    private List<String> features = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "feature_specs", nullable = false)
    @Builder.Default
    private List<FeatureSpec> featureSpecs = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "non_functional", nullable = false)
    @Builder.Default
    private List<NonFunctionalRequirement> nonFunctional = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private ProjectEntityInfo entity;

    @JdbcTypeCode(SqlTypes.JSON)
    private ProjectLinks links;

    // ── Share link and email ──────────────────────────────────────────────────

    /** Random id the share token is derived from ({@code LeadLinkTokens}); replaced when the link is regenerated. */
    @Column(name = "link_id", unique = true)
    private UUID linkId;

    @Column(name = "link_expires_at")
    private LocalDateTime linkExpiresAt;

    @Column(name = "link_revoked_at")
    private LocalDateTime linkRevokedAt;

    /** Number of emails queued so far; part of the outbox dedup key. */
    @Column(name = "email_send_count", nullable = false)
    private int emailSendCount;

    /** When the last email was queued; drives the cooldown. */
    @Column(name = "last_emailed_at")
    private LocalDateTime lastEmailedAt;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /** The project created on activation; set exactly when the status is {@code CLAIMED}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", unique = true)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claimed_by")
    private User claimedBy;

    @Column(name = "claimed_at")
    private LocalDateTime claimedAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** Null for a website lead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", updatable = false)
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by")
    private User updatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Computes the state of the share link (SD-epic-10 §2): no link id, then revoked or cancelled, then expired.
     *
     * @param now the current UTC wall time
     * @return the link state, never null
     */
    public ProjectLeadLinkState linkState(LocalDateTime now) {
        if (linkId == null) {
            return ProjectLeadLinkState.NONE;
        }
        if (linkRevokedAt != null || status == ProjectLeadStatus.CANCELLED) {
            return ProjectLeadLinkState.REVOKED;
        }
        return linkExpiresAt == null || !now.isBefore(linkExpiresAt)
                ? ProjectLeadLinkState.EXPIRED : ProjectLeadLinkState.ACTIVE;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }
}

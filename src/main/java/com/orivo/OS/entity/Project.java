package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.*;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.UUID;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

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
public class Project implements StepHolder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Human-readable unique identifier, e.g. "ORV-2025-0001". */
    @Column(unique = true)
    private String code;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectType type;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** Free-text features requested by the customer, stored as one JSON array column. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "features", nullable = false)
    @Builder.Default
    private List<String> features = new ArrayList<>();

    /** Agreed feature specifications (US-34), admin-entered on project detail; never null (empty list). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "feature_specs", nullable = false)
    @Builder.Default
    private List<FeatureSpec> featureSpecs = new ArrayList<>();

    /** Agreed non-functional requirements (US-34), admin-entered on project detail; never null (empty list). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "non_functional", nullable = false)
    @Builder.Default
    private List<NonFunctionalRequirement> nonFunctional = new ArrayList<>();

    /** URL of the customer's current live website, if this is a redesign project. */
    @Column(name = "current_website_url", length = 2048)
    private String currentWebsiteUrl;

    // ── Entity / legal info ───────────────────────────────────────────────────

    /** Owner's entity / legal info (type, name, phone, email, address, tax id, timezone), stored as one JSON column. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "entity")
    private ProjectEntityInfo entity;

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

    /** Owner's country when the project was created (074, US-127); never changes afterwards. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    @Builder.Default
    private CustomerCountry country = CustomerCountry.DEFAULT;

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

    /** Design, docs, repo, meeting, and board links, stored as one JSON column. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "links")
    private ProjectLinks links;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ProjectStatus status = ProjectStatus.ACTIVE;

    /** Final price quoted by admin after reviewing the project. */
    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    /**
     * Agreed rate per story point in the project currency (077, US-137); null for Fixed Price and until the first rate.
     * {@link #price} and {@link #developmentDays} stay null on a continuous project.
     */
    @Column(name = "point_rate", precision = 12, scale = 2)
    private BigDecimal pointRate;

    /** Development time in days, entered by the admin with the price (US-40); null until then. */
    @Column(name = "development_days")
    private Integer developmentDays;

    /**
     * Lifecycle step, the only stored lifecycle field (US-67); the stage is derived through {@link #getStage()}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "step", nullable = false, length = 60)
    @Builder.Default
    private ProjectStep step = ProjectStep.REQUIREMENT_ANALYSIS;

    /** Why the project was cancelled, e.g. "Identity verification failed". */
    @Column(name = "cancel_reason")
    private String cancelReason;

    // ── Contract signing (epic-3) ─────────────────────────────────────────────

    /**
     * Deprecated (US-36): legacy contract PDF key written by US-20 only. No longer written or read for
     * {@code contractAvailable}; the key lives on {@link Contract#getFileKey()}. Column kept (no destructive change).
     */
    @Column(name = "contract_file_key", length = 512)
    private String contractFileKey;

    @Column(name = "customer_signed_at")
    private LocalDateTime customerSignedAt;

    /** Admin who verified the identity; the name is shown to admins only. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "identity_verified_by")
    private User identityVerifiedBy;

    /** When the admin verified the customer's identity (UTC wall time); gates the customer's signature, cleared when the contract is regenerated (US-116). */
    @Column(name = "identity_verified_at")
    private LocalDateTime identityVerifiedAt;

    /** How the identity was verified (US-116); null on rows verified before it. Admins only. */
    @Enumerated(EnumType.STRING)
    @Column(name = "identity_verification_method", length = 20)
    private IdentityVerificationMethod identityVerificationMethod;

    /** The verifying admin's note (US-116); admins only, never logged or put in an activity. */
    @Column(name = "identity_verification_note", length = 1000)
    private String identityVerificationNote;

    @Enumerated(EnumType.STRING)
    @Column(name = "identity_verification_result", length = 20)
    private IdentityVerificationResult identityVerificationResult;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orivo_signed_by")
    private User orivoSignedBy;

    @Column(name = "orivo_signed_at")
    private LocalDateTime orivoSignedAt;

    @Column(precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal paid = BigDecimal.ZERO;

    /**
     * Share of {@link #paid} that comes from paid Change Request deposit invoices (US-30, SD-epic-4 §2.1); the
     * project's own paid amount is {@code paid - crPaid}. Never null.
     */
    @Column(name = "cr_paid", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal crPaid = BigDecimal.ZERO;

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

    /**
     * Tells whether the contract data of this project is frozen (US-40, SD-epic-3 §3): the step's
     * {@link ProjectStep#locksContractData()} (includes BUILD and HANDOVER, US-67).
     *
     * @return true when contract fields must not change any more
     */
    public boolean isContractDataLocked() {
        return step != null && step.locksContractData();
    }

    /**
     * Tells whether this project is billed per story point (US-137); a null contract type counts as Fixed Price.
     *
     * @return true for a continuous development project
     */
    public boolean isContinuous() {
        return ProjectContractType.orDefault(contractType).isContinuous();
    }

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
        updatedAt = AppTime.nowUtc();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }
}

package com.orivo.OS.dto.response;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.entity.enums.CustomerCountry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.List;

/**
 * Full project detail response including entity/legal info, collab fields, references, and activity.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectDetailResponse {

    private java.util.UUID id;
    private String code;
    private String name;
    private ProjectType type;
    private ProjectStatus status;
    /**
     * Reason and date of the current status (US-124), for the owner and admins; null when no change to it was recorded
     * (never paused, or finished before the history existed). After a resume it holds the resume reason.
     */
    private ProjectStatusInfoResponse statusInfo;

    /** Overall progress percentage derived from the step's stage. */
    private int progress;

    /** Customer's stated budget. */
    private BigDecimal budget;

    /** Admin-quoted price; null until admin reviews and sets it. */
    private BigDecimal price;
    /** Rate per story point (US-137); null for Fixed Price and until the first rate. */
    private BigDecimal pointRate;
    /** Suggested first rate; admins only, on continuous projects without a rate. */
    private BigDecimal defaultPointRate;
    /** Development time in days set with the price (US-40); null until set (old rows stay null). */
    private Integer developmentDays;
    private BigDecimal paid;

    /**
     * Share of {@code paid} from paid Change Request deposit invoices (US-30); the project's own paid amount is
     * {@code paid - crPaid}. Never null.
     */
    private BigDecimal crPaid;
    private LocalDate dueDate;
    private Instant createdAt;

    /** Full name of the assigned lead, or null if unassigned. */
    private String leadName;

    /** Full name of the project's customer. */
    private String customerName;

    /** HSL hue (0-359) for the customer's avatar colour. */
    private int customerAvatarHue;

    /** Computed attention flag (e.g. overdue, unpaid, pending review), or null if none applies. */
    private ProjectFlag flag;

    // ── Extended: project description & features ──────────────────────────────

    private String description;
    private List<String> features;
    /** Feature specifications (US-34); always an array, empty when none. */
    private List<FeatureSpec> featureSpecs;
    /** Non-functional requirements (US-34); always an array, empty when none. */
    private List<NonFunctionalRequirement> nonFunctional;
    private String currentWebsiteUrl;
    private List<ProjectReferenceResponse> references;
    private List<ProjectActivityResponse> recentActivity;

    // ── Extended: entity / legal info ─────────────────────────────────────────

    private EntityType entityType;
    private String entityName;
    private String entityPhone;
    private String entityEmail;
    private String entityAddress;
    private String entityTaxId;
    private String entityTimezone;
    /** Position of the person representing the entity; null when not provided (US-33). */
    private String entityUserPosition;

    // ── Extended: timeline & budget ───────────────────────────────────────────

    private ProjectTimeline timeline;
    /** Stored currency as is (legacy rows may hold EUR/SGD/AUD or null). */
    private BudgetCurrency budgetCurrency;

    /** Effective project currency (US-32): {@code budgetCurrency}, null -> VND. */
    private BudgetCurrency currency;

    /** Owner's country when the project was created (US-127). */
    private CustomerCountry country;

    /** Lifecycle step, never null; the stage is its prefix (US-67). */
    private ProjectStep step;

    /** True once the contract record has a generated PDF ({@code contracts.file_key}; the key is never exposed). */
    private boolean contractAvailable;
    /** Contract record (number, type, dates); null until a record exists (US-36). */
    private ContractInfoResponse contract;
    /**
     * True once the contract data is frozen (US-40): step {@code CONFIRM_PRICE_CONFIRMED} or any
     * {@code CONFIRM_CONTRACT_*} step, BUILD or HANDOVER. Contract fields are then read-only.
     */
    private boolean contractDataLocked;
    /**
     * When an admin verified the customer's identity (UTC instant); null when not verified, also after the owner
     * changed the signer information. The owner can sign only when it is set (US-116).
     */
    private Instant identityVerifiedAt;
    /** Method, note, verifier and time (US-116); admins only, null for customers and when not verified. */
    private IdentityVerificationResponse identityVerification;

    /** Whether the project can be completed (US-123); admins only, null for customers. */
    private ProjectCompletionResponse completion;
    /** Final balance to bill (US-122); admins only, null for customers and on continuous projects (US-141). */
    private ProjectBalanceResponse projectBalance;
    /** Totals of the period invoices (US-140), for the owner and admins; null for Fixed Price. */
    private ProjectBillingResponse billing;

    // ── Extended: style & detail ──────────────────────────────────────────────

    private String styleDescription;
    private String styleReferenceUrl;
    private String expectedUsers;

    // ── Extended: collab ──────────────────────────────────────────────────────

    private ProjectContractType contractType;
    private Boolean nda;

    // ── Design & docs links ───────────────────────────────────────────────────

    private ProjectLinks links;
}

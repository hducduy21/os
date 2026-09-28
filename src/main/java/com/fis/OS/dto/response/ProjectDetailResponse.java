package com.fis.OS.dto.response;

import com.fis.OS.entity.ProjectLinks;
import com.fis.OS.entity.enums.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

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
    private ProjectStage stage;
    private ProjectStatus status;

    /** Overall progress percentage derived from the current stage. */
    private int progress;

    /** Customer's stated budget. */
    private BigDecimal budget;

    /** Admin-quoted price; null until admin reviews and sets it. */
    private BigDecimal price;
    private BigDecimal paid;
    private LocalDate dueDate;
    private LocalDateTime createdAt;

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
    private Set<ProjectFeature> features;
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

    // ── Extended: timeline & budget ───────────────────────────────────────────

    private ProjectTimeline timeline;
    private BudgetCurrency budgetCurrency;
    /** Customer confirmation state of the admin price estimate. */
    private PriceConfirmationStatus priceConfirmationStatus;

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

package com.fis.OS.dto.request;

import com.fis.OS.entity.FeatureSpec;
import com.fis.OS.entity.NonFunctionalRequirement;
import com.fis.OS.entity.ProjectLinks;
import com.fis.OS.entity.enums.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request body for a partial update of a project's data (admin only).
 * Every field is optional; a null field means "no change".
 * Stage, price, and lead have dedicated endpoints and are not editable here.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateProjectRequest {

    // ── Entity / legal info ───────────────────────────────────────────────────

    private EntityType entityType;
    private String entityName;
    private String entityPhone;
    private String entityEmail;
    private String entityAddress;
    private String entityTaxId;
    private String entityTimezone;

    /**
     * Position of the person representing the entity (stored as {@code entity.userPosition}).
     * Null/absent = no change; blank clears it; otherwise trimmed, longer than 255 characters -> 400
     * {@code VALIDATION_ERROR}.
     */
    private String entityUserPosition;

    // ── General project info ──────────────────────────────────────────────────

    private String name;
    private ProjectType type;
    private String description;
    private ProjectTimeline timeline;
    private BigDecimal budget;

    /**
     * The project currency cannot be changed (US-32). Null/absent or the stored value (null stored = VND) is
     * accepted and changes nothing; any other value -> 400 {@code CURRENCY_NOT_CHANGEABLE}, nothing saved.
     * Kept as text so unknown values get the same error instead of a deserialisation error.
     */
    private String budgetCurrency;

    // ── Project details ───────────────────────────────────────────────────────

    private String currentWebsiteUrl;
    private String styleDescription;
    private String styleReferenceUrl;

    /** Free-text features. Replaces the whole list when provided; blank and duplicate entries are dropped. */
    private List<String> features;

    private String expectedUsers;

    /**
     * Feature specifications (US-34). Null/absent = no change; otherwise replaces the whole list in the order
     * sent (empty list clears it). Invalid entries -> 400 {@code INVALID_PROJECT_SPECS}, nothing saved.
     */
    private List<FeatureSpec> featureSpecs;

    /**
     * Non-functional requirements (US-34). Null/absent = no change; otherwise replaces the whole list in the
     * order sent (empty list clears it). Invalid entries -> 400 {@code INVALID_PROJECT_SPECS}, nothing saved.
     */
    private List<NonFunctionalRequirement> nonFunctional;

    // ── Collab ────────────────────────────────────────────────────────────────

    private ProjectContractType contractType;
    private Boolean nda;

    // ── Design & docs links ───────────────────────────────────────────────────

    /** Only non-null keys are applied; omitted keys keep their current value. */
    private ProjectLinks links;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    private ProjectStatus status;
    private LocalDate dueDate;
}

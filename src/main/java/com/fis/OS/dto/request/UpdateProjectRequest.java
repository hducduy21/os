package com.fis.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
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
 * Every field is optional; a null/absent field means "no change".
 * Clearing (BUG-021): an explicit blank string ({@code ""}) clears an optional field: the optional text fields
 * (every {@code entityXxx} text, description, currentWebsiteUrl, styleDescription, styleReferenceUrl,
 * expectedUsers, each {@code links} key) and the optional non-text fields {@code entityType}, {@code timeline},
 * {@code budget}, {@code dueDate} (for these the clear is recorded in {@code xxxCleared}). {@code name} cannot be
 * cleared. Stage, price, and lead have dedicated endpoints and are not editable here.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateProjectRequest {

    // ── Entity / legal info ───────────────────────────────────────────────────

    /** Null/absent = keep; {@code ""} clears; otherwise an exact {@link EntityType} name. */
    @Setter(lombok.AccessLevel.NONE)
    private EntityType entityType;
    /** True when the request sent {@code entityType: ""} (clear). */
    @JsonIgnore
    private boolean entityTypeCleared;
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
    /** Null/absent = keep; {@code ""} clears; otherwise an exact {@link ProjectTimeline} name. */
    @Setter(lombok.AccessLevel.NONE)
    private ProjectTimeline timeline;
    /** True when the request sent {@code timeline: ""} (clear). */
    @JsonIgnore
    private boolean timelineCleared;
    /** Customer budget. Null/absent = keep; {@code ""} clears; otherwise a number (or numeric string). */
    @Setter(lombok.AccessLevel.NONE)
    private BigDecimal budget;
    /** True when the request sent {@code budget: ""} (clear). */
    @JsonIgnore
    private boolean budgetCleared;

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
    /** Null/absent = keep; {@code ""} clears; otherwise an ISO date {@code yyyy-MM-dd}. */
    @Setter(lombok.AccessLevel.NONE)
    private LocalDate dueDate;
    /** True when the request sent {@code dueDate: ""} (clear). */
    @JsonIgnore
    private boolean dueDateCleared;

    // ── Typed setters (Java callers) ─────────────────────────────────────────

    /**
     * Sets the entity type to apply (null = keep) and resets the clear flag.
     *
     * @param entityType the value
     */
    public void setEntityType(EntityType entityType) {
        this.entityType = entityType;
        this.entityTypeCleared = false;
    }

    /**
     * Sets the timeline to apply (null = keep) and resets the clear flag.
     *
     * @param timeline the value
     */
    public void setTimeline(ProjectTimeline timeline) {
        this.timeline = timeline;
        this.timelineCleared = false;
    }

    /**
     * Sets the budget to apply (null = keep) and resets the clear flag.
     *
     * @param budget the value
     */
    public void setBudget(BigDecimal budget) {
        this.budget = budget;
        this.budgetCleared = false;
    }

    /**
     * Sets the due date to apply (null = keep) and resets the clear flag.
     *
     * @param dueDate the value
     */
    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
        this.dueDateCleared = false;
    }

    // ── JSON setters: null = keep, "" = clear, else parsed (BUG-021) ─────────

    /**
     * JSON binding of {@code entityType}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("entityType")
    public void readEntityType(Object raw) {
        setEntityType(raw == null || PatchValues.isClear(raw) ? null
                : PatchValues.toEnum(raw, EntityType.class, "entityType"));
        this.entityTypeCleared = PatchValues.isClear(raw);
    }

    /**
     * JSON binding of {@code timeline}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("timeline")
    public void readTimeline(Object raw) {
        setTimeline(raw == null || PatchValues.isClear(raw) ? null
                : PatchValues.toEnum(raw, ProjectTimeline.class, "timeline"));
        this.timelineCleared = PatchValues.isClear(raw);
    }

    /**
     * JSON binding of {@code budget}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("budget")
    public void readBudget(Object raw) {
        setBudget(raw == null || PatchValues.isClear(raw) ? null : PatchValues.toDecimal(raw, "budget"));
        this.budgetCleared = PatchValues.isClear(raw);
    }

    /**
     * JSON binding of {@code dueDate}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("dueDate")
    public void readDueDate(Object raw) {
        setDueDate(raw == null || PatchValues.isClear(raw) ? null : PatchValues.toDate(raw, "dueDate"));
        this.dueDateCleared = PatchValues.isClear(raw);
    }
}

package com.orivo.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
 * cleared ({@code ""} or whitespace -> 400 {@code VALIDATION_ERROR} {@code fieldErrors.name}). Stage, price, and lead have dedicated endpoints and are not editable here.
 * Bean Validation (US-10, SD-epic-1 §9): the same size/format limits as {@link CreateProjectRequest} but no
 * {@code @NotBlank} (blank = clear); violations -> 400 {@code VALIDATION_ERROR} with {@code data.fieldErrors}
 * ({@code features[i]} reported as {@code features}, link keys as {@code links.xxx}).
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
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String entityName;
    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_OR_BLANK_REGEX, message = ValidationRules.INVALID_PHONE)
    private String entityPhone;
    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String entityEmail;
    @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
    private String entityAddress;
    @Size(max = ValidationRules.TAX_ID_MAX, message = ValidationRules.MAX_50)
    private String entityTaxId;
    @Size(max = ValidationRules.TIMEZONE_MAX, message = ValidationRules.MAX_64)
    private String entityTimezone;

    /**
     * Position of the person representing the entity (stored as {@code entity.userPosition}).
     * Null/absent = no change; blank clears it; otherwise trimmed, longer than 255 characters -> 400
     * {@code VALIDATION_ERROR}.
     */
    private String entityUserPosition;

    // ── General project info ──────────────────────────────────────────────────

    /** Null/absent = keep; an empty or whitespace-only value is rejected (TC-US10-018); stored trimmed. */
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    @Pattern(regexp = ValidationRules.NOT_BLANK_REGEX, message = ValidationRules.NOT_BLANK)
    private String name;
    private ProjectType type;
    @Size(max = ValidationRules.DESCRIPTION_MAX, message = ValidationRules.MAX_10000)
    private String description;
    /** Null/absent = keep; {@code ""} clears; otherwise an exact {@link ProjectTimeline} name. */
    @Setter(lombok.AccessLevel.NONE)
    private ProjectTimeline timeline;
    /** True when the request sent {@code timeline: ""} (clear). */
    @JsonIgnore
    private boolean timelineCleared;
    /** Customer budget. Null/absent = keep; {@code ""} clears; otherwise a number (or numeric string). */
    @Setter(lombok.AccessLevel.NONE)
    @DecimalMin(value = ValidationRules.BUDGET_MIN, message = ValidationRules.BUDGET_NEGATIVE)
    @DecimalMax(value = ValidationRules.BUDGET_MAX, message = ValidationRules.BUDGET_TOO_LARGE)
    @Digits(integer = ValidationRules.BUDGET_INTEGER_DIGITS, fraction = ValidationRules.BUDGET_FRACTION_DIGITS,
            message = ValidationRules.BUDGET_DIGITS)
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

    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String currentWebsiteUrl;
    @Size(max = ValidationRules.LONG_TEXT_MAX, message = ValidationRules.MAX_5000)
    private String styleDescription;
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String styleReferenceUrl;

    /** Free-text features. Replaces the whole list when provided; blank and duplicate entries are dropped. */
    @Size(max = ValidationRules.FEATURES_MAX_ITEMS, message = ValidationRules.FEATURES_TOO_MANY)
    private List<@Size(max = ValidationRules.FEATURE_MAX, message = ValidationRules.FEATURE_ITEM_MAX_255)
            String> features;

    @Size(max = ValidationRules.EXPECTED_USERS_MAX, message = ValidationRules.MAX_500)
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
    @Valid
    private ProjectLinks links;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /** Null or the stored status; any other value -> 400 {@code STATUS_NOT_CHANGEABLE} (US-123). */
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

    /**
     * JSON binding of {@code entityEmail}: a whitespace-only value is a clear request (BUG-021) and is
     * bound as {@code ""}, which {@code @Email} accepts (BUG-058); the service then stores null.
     * Any other value is bound unchanged and validated by {@code @Email}/{@code @Size}.
     *
     * @param raw the raw JSON value (null = keep)
     */
    @JsonSetter("entityEmail")
    public void readEntityEmail(String raw) {
        this.entityEmail = raw != null && raw.isBlank() ? "" : raw;
    }
}

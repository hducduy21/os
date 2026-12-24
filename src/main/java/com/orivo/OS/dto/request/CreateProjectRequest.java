package com.orivo.OS.dto.request;

import com.orivo.OS.entity.enums.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request payload for creating a new project order (4-step wizard).
 * Bean Validation (US-10, SD-epic-1 §9): name/type/description required; size, email, phone, features and
 * budget limits from {@link ValidationRules}; violations -> 400 {@code VALIDATION_ERROR} with
 * {@code data.fieldErrors} keyed by field name ({@code features[i]} reported as {@code features}).
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class CreateProjectRequest {

    // ── Step 1: Entity / legal info ───────────────────────────────────────────

    /** Required. Legal or organisational type of the project owner. */
    private EntityType entityType;

    /** Required. Full legal name of the individual, shop, or company. */
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String entityName;

    /** Optional contact phone, e.g. "+84901234567"; blank means none (stored as null). */
    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_OR_BLANK_REGEX, message = ValidationRules.INVALID_PHONE)
    private String entityPhone;

    /** Required when {@code entityType} is set and is not {@code individual}; optional otherwise. */
    @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
    private String entityAddress;
    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String entityEmail;
    @Size(max = ValidationRules.TAX_ID_MAX, message = ValidationRules.MAX_50)
    private String entityTaxId;
    @Size(max = ValidationRules.TIMEZONE_MAX, message = ValidationRules.MAX_64)
    private String entityTimezone;

    /**
     * Optional position of the person representing the entity (stored as {@code entity.userPosition}).
     * Trimmed; blank means none; longer than 255 characters -> 400 {@code VALIDATION_ERROR}. Ignored (not stored)
     * when {@code entityType} is {@code individual}.
     */
    private String entityUserPosition;

    // ── Step 2: General project info ──────────────────────────────────────────

    /** Required. Human-readable project name. */
    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String name;

    @NotNull(message = ValidationRules.REQUIRED)
    private ProjectType type;

    /** Required. Description of current business operations and desired outcome. */
    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.DESCRIPTION_MAX, message = ValidationRules.MAX_10000)
    private String description;

    /** Required. Customer's expected delivery urgency. */
    private ProjectTimeline timeline;

    /** Customer's estimated budget. Team confirms the official price separately. */
    @DecimalMin(value = ValidationRules.BUDGET_MIN, message = ValidationRules.BUDGET_NEGATIVE)
    @DecimalMax(value = ValidationRules.BUDGET_MAX, message = ValidationRules.BUDGET_TOO_LARGE)
    @Digits(integer = ValidationRules.BUDGET_INTEGER_DIGITS, fraction = ValidationRules.BUDGET_FRACTION_DIGITS,
            message = ValidationRules.BUDGET_DIGITS)
    private BigDecimal budget;

    /**
     * Project currency (US-32): {@code VND} or {@code USD}; absent/null -> default of the owner's
     * country (US-127). Stored even without a budget.
     * Kept as text so any other value (EUR, SGD, AUD, unknown, blank) is answered with 400
     * {@code UNSUPPORTED_CURRENCY} instead of a deserialisation error; parsed by
     * {@code ProjectMoney.parseCreateCurrency}.
     */
    private String budgetCurrency;

    // ── Step 3: Project details (optional) ────────────────────────────────────

    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String currentWebsiteUrl;
    @Size(max = ValidationRules.LONG_TEXT_MAX, message = ValidationRules.MAX_5000)
    private String styleDescription;
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String styleReferenceUrl;
    /** Free-text features, e.g. "Blog", "Online booking". Blank and duplicate entries are dropped. */
    @Size(max = ValidationRules.FEATURES_MAX_ITEMS, message = ValidationRules.FEATURES_TOO_MANY)
    private List<@NotBlank(message = ValidationRules.FEATURE_ITEM_BLANK)
            @Size(max = ValidationRules.FEATURE_MAX, message = ValidationRules.FEATURE_ITEM_MAX_255) String> features;
    @Size(max = ValidationRules.EXPECTED_USERS_MAX, message = ValidationRules.MAX_500)
    private String expectedUsers;

    // ── Step 4: Collab ────────────────────────────────────────────────────────

    /** Cooperation model: FIXED_PRICE (default when null) or CONTINUOUS. */
    private ProjectContractType contractType;

    /** When true, the team will send an NDA before discussing the project. */
    private boolean nda = false;
}

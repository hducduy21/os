package com.orivo.OS.dto.request;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import jakarta.validation.Valid;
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
 * Data of a project lead, for create and full replace (US-101/US-102, SD-epic-10 §6.1). Shape limits are those of
 * {@link CreateProjectRequest} ({@link ValidationRules}); the cross-field rules, the currency and contract type and
 * the spec lists are checked by {@code ProjectLeadFields}. Every field except {@code name} and {@code type} is
 * optional; blank text means none.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class ProjectLeadRequest {

    // ── Contact ───────────────────────────────────────────────────────────────

    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String contactName;

    /** Email or phone is required (checked by {@code ProjectLeadFields}). */
    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String contactEmail;

    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_OR_BLANK_REGEX, message = ValidationRules.INVALID_PHONE)
    private String contactPhone;

    @Size(max = ValidationRules.LONG_TEXT_MAX, message = ValidationRules.MAX_5000)
    private String internalNotes;

    // ── Project ───────────────────────────────────────────────────────────────

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String name;

    @NotNull(message = ValidationRules.REQUIRED)
    private ProjectType type;

    /** Optional for a draft; required once the lead is shared. */
    @Size(max = ValidationRules.DESCRIPTION_MAX, message = ValidationRules.MAX_10000)
    private String description;

    private ProjectTimeline timeline;

    @DecimalMin(value = ValidationRules.BUDGET_MIN, message = ValidationRules.BUDGET_NEGATIVE)
    @DecimalMax(value = ValidationRules.BUDGET_MAX, message = ValidationRules.BUDGET_TOO_LARGE)
    @Digits(integer = ValidationRules.BUDGET_INTEGER_DIGITS, fraction = ValidationRules.BUDGET_FRACTION_DIGITS,
            message = ValidationRules.BUDGET_DIGITS)
    private BigDecimal budget;

    /** {@code VIETNAM} or {@code GLOBAL} (US-127); absent = VIETNAM on create, unchanged on update. */
    @Pattern(regexp = ValidationRules.COUNTRY_REGEX, message = ValidationRules.INVALID_COUNTRY)
    private String country;

    /**
     * {@code VND} or {@code USD}; absent = default of the country. Text, so a bad value is a field error instead of an
     * unreadable body.
     */
    private String budgetCurrency;

    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String currentWebsiteUrl;

    @Size(max = ValidationRules.LONG_TEXT_MAX, message = ValidationRules.MAX_5000)
    private String styleDescription;

    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String styleReferenceUrl;

    @Size(max = ValidationRules.EXPECTED_USERS_MAX, message = ValidationRules.MAX_500)
    private String expectedUsers;

    /** {@code FIXED_PRICE}, {@code CONTINUOUS} or none; text for the same reason as {@link #budgetCurrency}. */
    private String contractType;

    private Boolean nda;

    @Size(max = ValidationRules.FEATURES_MAX_ITEMS, message = ValidationRules.FEATURES_TOO_MANY)
    private List<@NotBlank(message = ValidationRules.FEATURE_ITEM_BLANK)
            @Size(max = ValidationRules.FEATURE_MAX, message = ValidationRules.FEATURE_ITEM_MAX_255) String> features;

    /** Checked by {@code ProjectSpecs} (400 {@code INVALID_PROJECT_SPECS}). */
    private List<FeatureSpec> featureSpecs;

    /** Checked by {@code ProjectSpecs} (400 {@code INVALID_PROJECT_SPECS}). */
    private List<NonFunctionalRequirement> nonFunctional;

    // ── Entity / legal info ───────────────────────────────────────────────────

    private EntityType entityType;

    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String entityName;

    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_OR_BLANK_REGEX, message = ValidationRules.INVALID_PHONE)
    private String entityPhone;

    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String entityEmail;

    /** Required when {@link #entityType} is set and is not {@code individual}. */
    @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
    private String entityAddress;

    @Size(max = ValidationRules.TAX_ID_MAX, message = ValidationRules.MAX_50)
    private String entityTaxId;

    @Size(max = ValidationRules.TIMEZONE_MAX, message = ValidationRules.MAX_64)
    private String entityTimezone;

    /** Not stored when {@link #entityType} is {@code individual}. */
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String entityUserPosition;

    @Valid
    private ProjectLinks links;

    /**
     * Sets the contact email without surrounding whitespace, so a padded or blank value is not a format error.
     *
     * @param contactEmail the raw value; may be null
     */
    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail == null ? null : contactEmail.trim();
    }

    /**
     * Sets the entity email without surrounding whitespace, so a padded or blank value is not a format error.
     *
     * @param entityEmail the raw value; may be null
     */
    public void setEntityEmail(String entityEmail) {
        this.entityEmail = entityEmail == null ? null : entityEmail.trim();
    }
}

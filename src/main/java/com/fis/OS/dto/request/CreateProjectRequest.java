package com.fis.OS.dto.request;

import com.fis.OS.entity.enums.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request payload for creating a new project order (4-step wizard).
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
    private String entityName;

    /** Required. Contact phone in E.164 format, e.g. "+84901234567". */
    private String entityPhone;

    private String entityAddress;
    private String entityEmail;
    private String entityTaxId;
    private String entityTimezone;

    /**
     * Optional position of the person representing the entity (stored as {@code entity.userPosition}).
     * Trimmed; blank means none; longer than 255 characters -> 400 {@code VALIDATION_ERROR}.
     */
    private String entityUserPosition;

    // ── Step 2: General project info ──────────────────────────────────────────

    /** Required. Human-readable project name. */
    private String name;

    private ProjectType type;

    /** Required. Description of current business operations and desired outcome. */
    private String description;

    /** Required. Customer's expected delivery urgency. */
    private ProjectTimeline timeline;

    /** Customer's estimated budget. Team confirms the official price separately. */
    private BigDecimal budget;

    /**
     * Project currency (US-32): {@code VND} or {@code USD}; absent/null -> VND. Stored even without a budget.
     * Kept as text so any other value (EUR, SGD, AUD, unknown, blank) is answered with 400
     * {@code UNSUPPORTED_CURRENCY} instead of a deserialisation error; parsed by
     * {@code ProjectMoney.parseCreateCurrency}.
     */
    private String budgetCurrency;

    // ── Step 3: Project details (optional) ────────────────────────────────────

    private String currentWebsiteUrl;
    private String styleDescription;
    private String styleReferenceUrl;
    /** Free-text features, e.g. "Blog", "Online booking". Blank and duplicate entries are dropped. */
    private List<String> features;
    private String expectedUsers;

    // ── Step 4: Collab ────────────────────────────────────────────────────────

    /** Required. Preferred commercial arrangement. */
    private ProjectContractType contractType;

    /** When true, the team will send an NDA before discussing the project. */
    private boolean nda = false;
}

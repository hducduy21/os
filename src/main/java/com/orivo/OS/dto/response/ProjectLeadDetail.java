package com.orivo.OS.dto.response;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Full project lead for admins (SD-epic-10 §6.1), incl. contact data and internal notes. Never use it for the
 * public view.
 *
 * @author Claude Code
 */
@Getter
@Builder
public class ProjectLeadDetail {

    private UUID id;
    private ProjectLeadSource source;
    private ProjectLeadStatus status;

    private String contactName;
    private String contactEmail;
    private String contactPhone;
    private String internalNotes;

    /** Null only for a website lead no admin has edited yet. */
    private String name;
    private ProjectType type;
    private String description;
    private ProjectTimeline timeline;
    private BigDecimal budget;
    private BudgetCurrency budgetCurrency;
    private CustomerCountry country;
    private String currentWebsiteUrl;
    private String styleDescription;
    private String styleReferenceUrl;
    private String expectedUsers;
    private ProjectContractType contractType;
    private boolean nda;
    private List<String> features;
    private List<FeatureSpec> featureSpecs;
    private List<NonFunctionalRequirement> nonFunctional;

    private EntityType entityType;
    private String entityName;
    private String entityPhone;
    private String entityEmail;
    private String entityAddress;
    private String entityTaxId;
    private String entityTimezone;
    private String entityUserPosition;

    /** Never null; keys may be null. */
    private ProjectLinks links;

    private ProjectLeadLinkResponse link;
    private Instant lastEmailedAt;
    /** Status of the newest lead email; null when none was sent. */
    private EmailOutboxStatus lastEmailStatus;

    private UUID projectId;
    private String projectCode;
    private Instant claimedAt;
    private String claimedByName;
    private String claimedByEmail;
    private Instant cancelledAt;
    /** Null for website leads. */
    private String createdByName;
    private Instant createdAt;
    private Instant updatedAt;
}

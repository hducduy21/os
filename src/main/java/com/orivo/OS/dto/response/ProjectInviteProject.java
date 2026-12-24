package com.orivo.OS.dto.response;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Requirement data of a lead shown to anyone holding the share link (US-103, SD-epic-10 §6.2). Whitelist: contact
 * details are masked; internal notes, lead id, admins, the entity's private data and the repo/meeting/board links
 * must never be added.
 *
 * @author Claude Code
 */
@Getter
@Builder
public class ProjectInviteProject {

    private String name;
    private ProjectType type;
    private String description;
    private ProjectTimeline timeline;
    private BigDecimal budget;
    private BudgetCurrency budgetCurrency;
    /** Default of the register form only; the project takes the country of the claiming account. */
    private CustomerCountry country;
    private List<String> features;
    private List<FeatureSpec> featureSpecs;
    private List<NonFunctionalRequirement> nonFunctional;
    private String currentWebsiteUrl;
    private String styleDescription;
    private String styleReferenceUrl;
    private String expectedUsers;
    private ProjectContractType contractType;
    private boolean nda;
    private EntityType entityType;
    private String entityName;
    private String designLink;
    private String documentsLink;
    private String contactName;
    /** First character + {@code ***@} + domain. */
    private String contactEmailMasked;
    /** {@code ***} + last 3 digits. */
    private String contactPhoneMasked;
}

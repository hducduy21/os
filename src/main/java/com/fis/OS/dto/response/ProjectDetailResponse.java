package com.fis.OS.dto.response;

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
 * Full project detail response including description, features, references, and recent activity.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectDetailResponse {

    private Long id;
    private String code;
    private String name;
    private ProjectType type;
    private ProjectDomain domain;
    private ProjectMarket market;
    private PackageType packageType;
    private ProjectStage stage;
    private ProjectStatus status;

    /** Overall progress percentage derived from the current stage. */
    private int progress;

    private BigDecimal price;
    private BigDecimal paid;
    private LocalDate dueDate;
    private LocalDateTime createdAt;

    /** Full name of the assigned lead, or null if unassigned. */
    private String leadName;

    /** Full name of the project's customer. */
    private String customerName;

    // Extended fields
    private String description;
    private LocalDate targetLaunch;
    private String audience;
    private Set<ProjectFeature> features;
    private Set<String> targetCountries;
    private String inspirationUrl;
    private String currentWebsiteUrl;
    private ProjectComplexity complexity;
    private List<ProjectReferenceResponse> references;
    private List<ProjectActivityResponse> recentActivity;
}

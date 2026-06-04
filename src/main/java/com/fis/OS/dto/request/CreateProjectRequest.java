package com.fis.OS.dto.request;

import com.fis.OS.entity.enums.PackageType;
import com.fis.OS.entity.enums.ProjectComplexity;
import com.fis.OS.entity.enums.ProjectDomain;
import com.fis.OS.entity.enums.ProjectFeature;
import com.fis.OS.entity.enums.ProjectMarket;
import com.fis.OS.entity.enums.ProjectType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.Set;

/**
 * Request payload for creating a new project order.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class CreateProjectRequest {

    private String name;
    private ProjectType type;
    private ProjectDomain domain;
    private ProjectMarket market;
    private PackageType packageType;
    private String description;
    private LocalDate targetLaunch;
    private String audience;
    private Set<ProjectFeature> features;
    private Set<String> targetCountries;
    private String inspirationUrl;
    private String currentWebsiteUrl;
    private ProjectComplexity complexity;
}

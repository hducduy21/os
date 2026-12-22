package com.orivo.OS.support;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.PortalLinks;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Shared fixtures of the project lead tests (epic-10).
 *
 * @author Claude Code
 */
public final class LeadTestData {

    public static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    public static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private LeadTestData() {
    }

    public static LeadLinkTokens tokens() {
        return new LeadLinkTokens(new MockEnvironment()
                .withProperty("app.leads.link-secret", "test-only-link-secret-0123456789-abcdef"));
    }

    public static PortalLinks portalLinks() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl("https://orivo.test");
        return new PortalLinks(properties);
    }

    /** A complete draft lead without a link. */
    public static ProjectLead draft() {
        ProjectLead lead = ProjectLead.builder()
                .id(UUID.randomUUID())
                .source(ProjectLeadSource.ADMIN)
                .status(ProjectLeadStatus.DRAFT)
                .contactName("Nam")
                .contactEmail("nam@example.com")
                .contactPhone("0901234567")
                .name("Shop")
                .type(ProjectType.WEBSITE)
                .description("An online shop")
                .build();
        lead.setCreatedAt(NOW_UTC);
        return lead;
    }

    /** A shared lead with an active link. */
    public static ProjectLead shared() {
        ProjectLead lead = draft();
        lead.setStatus(ProjectLeadStatus.SHARED);
        lead.setLinkId(UUID.randomUUID());
        lead.setLinkExpiresAt(NOW_UTC.plusDays(10));
        return lead;
    }
}

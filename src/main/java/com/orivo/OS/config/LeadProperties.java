package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Binding for {@code app.leads.*} (SD-epic-10 §9): share link lifetime, public rate limits and email cooldown. The
 * optional link secret ({@code app.leads.link-secret}) is deliberately not bound here: {@code LeadLinkTokens} reads
 * it literally through {@link RawPropertyLookup}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.leads")
public class LeadProperties {

    /** Lifetime of a new or renewed share link. */
    private Duration linkTtl = Duration.ofDays(30);

    /** Public invite views allowed per client IP and window. */
    private int viewMaxPerIp = 60;

    /** Window of {@link #viewMaxPerIp}. */
    private Duration viewWindow = Duration.ofMinutes(1);

    /** Website form submissions allowed per client IP and window. */
    private int submitMaxPerIp = 5;

    /** Window of {@link #submitMaxPerIp}. */
    private Duration submitWindow = Duration.ofHours(1);

    /** Minimum time between two emails of the same lead. */
    private Duration emailCooldown = Duration.ofSeconds(60);
}

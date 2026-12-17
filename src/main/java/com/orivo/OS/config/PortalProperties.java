package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binding for {@code app.portal.*} (SD-epic-5 §8): the frontend origin used for links in emails.
 * Env: {@code APP_PORTAL_BASE_URL}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.portal")
public class PortalProperties {

    /** Frontend origin without a trailing path, e.g. {@code https://portal.example.com}. */
    private String baseUrl = "http://localhost:5173";
}

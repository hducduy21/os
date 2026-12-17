package com.orivo.OS.config;

import org.apache.commons.logging.Log;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates and logs the Liquibase parameters of migration 050 (timestamps to UTC, SD-epic-3 §21.3/§21.4)
 * before any DB access.
 * <p>
 * {@code legacyZone} ({@code APP_LEGACY_TIMESTAMP_ZONE}, else the JVM default zone captured by
 * {@code OsApplication.main}) is substituted literally into the changelog SQL, so it must match
 * {@link #ZONE_PATTERN}; the changelog additionally checks {@code pg_timezone_names}.
 * {@code timestampEvidenceCheck} must be {@code on} or {@code off}. Startup logs the zone used (INFO).
 * Skipped when Liquibase is disabled. Registered in {@code META-INF/spring.factories}.
 *
 * @author Claude Code
 */
public class TimestampMigrationEnvPostProcessor implements EnvironmentPostProcessor, Ordered {

    /** Liquibase parameter holding the old JVM zone. */
    static final String LEGACY_ZONE_PROPERTY = "spring.liquibase.parameters.legacyZone";
    /** Liquibase parameter switching the evidence cross-check. */
    static final String EVIDENCE_CHECK_PROPERTY = "spring.liquibase.parameters.timestampEvidenceCheck";
    /** Allowed zone id characters (no quotes, no whitespace): safe to place in SQL text. */
    static final Pattern ZONE_PATTERN = Pattern.compile("^[A-Za-z0-9_+\\-/]{1,64}$");
    /** Accepted evidence-check values. */
    static final Set<String> EVIDENCE_CHECK_VALUES = Set.of("on", "off");

    private final Log log;

    /**
     * Creates the post-processor with Boot's deferred logger (replayed once logging is initialised,
     * before the context and Liquibase start).
     *
     * @param logFactory deferred log factory supplied by Spring Boot
     * @author Claude Code
     */
    public TimestampMigrationEnvPostProcessor(DeferredLogFactory logFactory) {
        this.log = logFactory.getLog(TimestampMigrationEnvPostProcessor.class);
    }

    /**
     * Validates the migration 050 parameters and logs the zone used.
     *
     * @param environment the environment, config data already loaded
     * @param application the application being started (unused)
     * @throws IllegalStateException when a parameter is missing or invalid
     * @author Claude Code
     */
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getProperty("spring.liquibase.enabled", Boolean.class, Boolean.TRUE)) {
            return;
        }
        String zone = validateZone(resolve(environment, LEGACY_ZONE_PROPERTY));
        String evidenceCheck = validateEvidenceCheck(resolve(environment, EVIDENCE_CHECK_PROPERTY));
        log.info("postProcessEnvironment - timestamp migration 050 legacyZone=" + zone
                + " timestampEvidenceCheck=" + evidenceCheck);
    }

    /**
     * Resolves a property; an unresolvable placeholder is reported as missing (property name only).
     *
     * @param environment the environment
     * @param property    property name
     * @return the resolved value, or null when absent/unresolvable
     * @author Claude Code
     */
    static String resolve(ConfigurableEnvironment environment, String property) {
        try {
            return environment.getProperty(property);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Checks the legacy zone id.
     *
     * @param zone the resolved value
     * @return the zone id (not trimmed: Liquibase receives the raw value)
     * @throws IllegalStateException when missing or not matching {@link #ZONE_PATTERN}
     * @author Claude Code
     */
    static String validateZone(String zone) {
        if (zone == null || !ZONE_PATTERN.matcher(zone).matches()) {
            throw new IllegalStateException("Invalid or missing legacy timestamp zone for migration 050 ("
                    + LEGACY_ZONE_PROPERTY + "): set APP_LEGACY_TIMESTAMP_ZONE to an IANA zone id such as UTC"
                    + " or Asia/Ho_Chi_Minh");
        }
        return zone;
    }

    /**
     * Checks the evidence-check switch.
     *
     * @param value the resolved value
     * @return {@code on} or {@code off}
     * @throws IllegalStateException for any other value
     * @author Claude Code
     */
    static String validateEvidenceCheck(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!EVIDENCE_CHECK_VALUES.contains(normalized)) {
            throw new IllegalStateException("Invalid " + EVIDENCE_CHECK_PROPERTY
                    + " (APP_TIMESTAMP_EVIDENCE_CHECK): expected on or off");
        }
        return normalized;
    }

    /**
     * Runs after config data (all profiles) is loaded.
     *
     * @return lowest precedence
     * @author Claude Code
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}

package com.orivo.OS.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Fails startup before any DB access when a required datasource variable is unset (BUG-052).
 * <p>
 * Boot binds {@code spring.datasource.*} with unresolvable placeholders left as literal text, so an
 * unset {@code DB_URL} / {@code DB_USERNAME} / {@code DB_PASSWORD} reached the JDBC driver as
 * {@code ${DB_...}}. This post-processor runs after all config files and profiles are loaded and
 * checks the raw values (see {@link RawPropertyLookup}); the error names the missing variables only,
 * never a value. There is no fallback database. Registered in {@code META-INF/spring.factories}.
 *
 * @author Claude Code
 */
public class RequiredDatasourceEnvPostProcessor implements EnvironmentPostProcessor, Ordered {

    /** Checked datasource properties, in message order. */
    static final List<String> PROPERTIES = List.of(
            "spring.datasource.url", "spring.datasource.username", "spring.datasource.password");

    /** Properties whose value must not be blank (an empty password may be legitimate). */
    private static final List<String> NON_BLANK = List.of("spring.datasource.url", "spring.datasource.username");

    /**
     * Validates the datasource properties of the prepared environment.
     *
     * @param environment the environment, config data already loaded
     * @param application the application being started (unused)
     * @throws IllegalStateException naming the missing variable(s) when any is unset
     * @author Claude Code
     */
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        List<String> missing = findMissing(environment);
        if (!missing.isEmpty()) {
            throw new IllegalStateException(messageFor(missing));
        }
    }

    /**
     * Returns the names (environment variable, or property when not a placeholder) that are unset.
     * A property absent from every source is not reported (no datasource configured at all).
     *
     * @param environment the environment to inspect
     * @return missing names in {@link #PROPERTIES} order; empty when everything is set
     * @author Claude Code
     */
    static List<String> findMissing(ConfigurableEnvironment environment) {
        List<String> missing = new ArrayList<>();
        for (String property : PROPERTIES) {
            Optional<String> raw = RawPropertyLookup.findRaw(environment, property);
            if (raw.isEmpty()) {
                continue;
            }
            boolean mustNotBeBlank = NON_BLANK.contains(property);
            Optional<RawPropertyLookup.Placeholder> placeholder = RawPropertyLookup.parseSinglePlaceholder(raw.get());
            if (placeholder.isPresent()) {
                if (placeholder.get().defaultValue() != null) {
                    continue;
                }
                String variable = placeholder.get().name();
                Optional<String> value = RawPropertyLookup.findRaw(environment, variable);
                if (value.isEmpty() || (mustNotBeBlank && value.get().isBlank())) {
                    missing.add(variable);
                }
            } else if (mustNotBeBlank && raw.get().isBlank()) {
                missing.add(property);
            }
        }
        return missing;
    }

    /**
     * Builds the startup failure message; contains variable names only.
     *
     * @param missing the missing names
     * @return the message
     * @author Claude Code
     */
    static String messageFor(List<String> missing) {
        return "Missing required environment variable(s): " + String.join(", ", missing)
                + ". Set them (see OS/.env.example) or run with the 'local' profile; no fallback database is used.";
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

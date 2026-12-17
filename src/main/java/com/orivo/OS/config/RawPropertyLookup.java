package com.orivo.OS.config;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads property values <b>without</b> Spring placeholder resolution (BUG-051 / BUG-052).
 * <p>
 * Spring resolves {@code ${...}} recursively inside resolved values, so a secret such as
 * {@code a${x}b} would be treated as a placeholder and the resulting exception message would
 * contain the whole secret. This helper walks the environment's property sources in precedence
 * order and returns the raw (unresolved) value instead. It never logs and never puts values
 * into exception messages.
 *
 * @author Claude Code
 */
public final class RawPropertyLookup {

    /** Name of Boot's attached view over all sources; skipped to read the real sources directly. */
    static final String ATTACHED_SOURCE_NAME = "configurationProperties";

    /** A value that is exactly one placeholder: {@code ${NAME}} or {@code ${NAME:default}}. */
    private static final Pattern SINGLE_PLACEHOLDER = Pattern.compile("^\\$\\{([^:{}$]+)(?::(.*))?}$", Pattern.DOTALL);

    private RawPropertyLookup() {
    }

    /**
     * Returns the raw value of {@code name} from the highest-precedence property source that defines it.
     *
     * @param environment the environment to read
     * @param name        the property name (relaxed names are honoured by the system environment source)
     * @return the unresolved value, or empty when no source defines it
     * @author Claude Code
     */
    public static Optional<String> findRaw(ConfigurableEnvironment environment, String name) {
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (ATTACHED_SOURCE_NAME.equals(source.getName())) {
                continue;
            }
            Object value = source.getProperty(name);
            if (value != null) {
                return Optional.of(String.valueOf(value));
            }
        }
        return Optional.empty();
    }

    /**
     * Parses a value that consists of exactly one placeholder.
     *
     * @param raw the raw property value
     * @return the placeholder, or empty when {@code raw} is a literal or a more complex expression
     * @author Claude Code
     */
    public static Optional<Placeholder> parseSinglePlaceholder(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        Matcher matcher = SINGLE_PLACEHOLDER.matcher(raw.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new Placeholder(matcher.group(1).trim(), matcher.group(2)));
    }

    /**
     * Returns whether the value contains a placeholder prefix.
     *
     * @param raw the raw property value
     * @return true when {@code raw} contains {@code ${}
     * @author Claude Code
     */
    public static boolean containsPlaceholder(String raw) {
        return raw != null && raw.contains("${");
    }

    /**
     * Resolves {@code property} with <b>one</b> level of indirection and uses the referenced value literally:
     * a literal value is returned as is; {@code ${NAME}} / {@code ${NAME:default}} returns the raw value of
     * {@code NAME} (or the default) without resolving placeholders inside it. Any other expression is resolved
     * by Spring; a failure is rethrown without the original message or cause, so no value can leak.
     *
     * @param environment the environment to read
     * @param property    the property to resolve
     * @return the literal value, or empty when the property or the referenced variable is not defined
     * @throws IllegalStateException naming only {@code property} when a complex expression cannot be resolved
     * @author Claude Code
     */
    public static Optional<String> resolveLiteral(ConfigurableEnvironment environment, String property) {
        Optional<String> raw = findRaw(environment, property);
        if (raw.isEmpty() || !containsPlaceholder(raw.get())) {
            return raw;
        }
        Optional<Placeholder> placeholder = parseSinglePlaceholder(raw.get());
        if (placeholder.isPresent()) {
            Optional<String> referenced = findRaw(environment, placeholder.get().name());
            if (referenced.isPresent()) {
                return referenced;
            }
            String fallback = placeholder.get().defaultValue();
            if (fallback == null) {
                return Optional.empty();
            }
            return containsPlaceholder(fallback) ? resolveGuarded(environment, property, fallback) : Optional.of(fallback);
        }
        return resolveGuarded(environment, property, raw.get());
    }

    private static Optional<String> resolveGuarded(ConfigurableEnvironment environment, String property, String expression) {
        try {
            return Optional.of(environment.resolveRequiredPlaceholders(expression));
        } catch (IllegalArgumentException ex) {
            // Deliberately drop message and cause: Spring puts the full value into them.
            throw new IllegalStateException("Could not resolve property '" + property
                    + "' (value not shown); set it to a literal value or a single ${ENV_VAR} reference");
        }
    }

    /**
     * A single placeholder reference.
     *
     * @param name         the referenced property / environment variable name
     * @param defaultValue the default after {@code :}, or null when there is none
     * @author Claude Code
     */
    public record Placeholder(String name, String defaultValue) {
    }
}

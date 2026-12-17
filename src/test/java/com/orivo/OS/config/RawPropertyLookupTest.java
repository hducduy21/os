package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.AbstractEnvironment;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link RawPropertyLookup} (BUG-051): raw reads, one-level follow, literal use, no value leaks.
 *
 * @author Claude Code
 */
class RawPropertyLookupTest {

    private static final String PROP = "app.jwt.secret";
    private static final String SECRET_WITH_PLACEHOLDERS =
            "abc${x}def${JWT_SECRET}ghi-0123456789-0123456789-0123456789-0123456789-0123456789-xyz";

    /** Environment with no default (system) sources; sources added in precedence order. */
    @SafeVarargs
    static ConfigurableEnvironment env(Map<String, Object>... sources) {
        ConfigurableEnvironment environment = new AbstractEnvironment() {
        };
        for (int i = 0; i < sources.length; i++) {
            environment.getPropertySources().addLast(new MapPropertySource("source-" + i, sources[i]));
        }
        return environment;
    }

    // ---- findRaw ----

    @Test
    void findRaw_highestPrecedenceSourceWins() {
        ConfigurableEnvironment environment = env(Map.of("k", "first"), Map.of("k", "second"));

        assertThat(RawPropertyLookup.findRaw(environment, "k")).contains("first");
    }

    @Test
    void findRaw_skipsAttachedConfigurationPropertiesSource() {
        ConfigurableEnvironment environment = env(Map.of("k", "real"));
        environment.getPropertySources().addFirst(
                new MapPropertySource(RawPropertyLookup.ATTACHED_SOURCE_NAME, Map.of("k", "attached")));

        assertThat(RawPropertyLookup.findRaw(environment, "k")).contains("real");
    }

    @Test
    void findRaw_returnsValueUnresolved() {
        ConfigurableEnvironment environment = env(Map.of("k", "${OTHER}"), Map.of("OTHER", "x"));

        assertThat(RawPropertyLookup.findRaw(environment, "k")).contains("${OTHER}");
    }

    @Test
    void findRaw_absent_empty() {
        assertThat(RawPropertyLookup.findRaw(env(Map.of("a", "b")), "k")).isEmpty();
    }

    @Test
    void findRaw_nonStringValue_convertedToString() {
        assertThat(RawPropertyLookup.findRaw(env(Map.of("k", 42)), "k")).contains("42");
    }

    // ---- parseSinglePlaceholder / containsPlaceholder ----

    @Test
    void parseSinglePlaceholder_nameOnly() {
        assertThat(RawPropertyLookup.parseSinglePlaceholder("${JWT_SECRET}"))
                .contains(new RawPropertyLookup.Placeholder("JWT_SECRET", null));
    }

    @Test
    void parseSinglePlaceholder_withDefault_andEmptyDefault() {
        assertThat(RawPropertyLookup.parseSinglePlaceholder(" ${DB_URL:jdbc:postgresql://h:5432/db} "))
                .contains(new RawPropertyLookup.Placeholder("DB_URL", "jdbc:postgresql://h:5432/db"));
        assertThat(RawPropertyLookup.parseSinglePlaceholder("${DB_PASSWORD:}"))
                .contains(new RawPropertyLookup.Placeholder("DB_PASSWORD", ""));
    }

    @Test
    void parseSinglePlaceholder_literalOrComplex_empty() {
        assertThat(RawPropertyLookup.parseSinglePlaceholder(null)).isEmpty();
        assertThat(RawPropertyLookup.parseSinglePlaceholder("literal")).isEmpty();
        assertThat(RawPropertyLookup.parseSinglePlaceholder("pre-${X}")).isEmpty();
        assertThat(RawPropertyLookup.parseSinglePlaceholder("${A}${B}")).isEmpty();
    }

    @Test
    void containsPlaceholder_detectsPrefixOnly() {
        assertThat(RawPropertyLookup.containsPlaceholder("a${b")).isTrue();
        assertThat(RawPropertyLookup.containsPlaceholder("a$b{c}")).isFalse();
        assertThat(RawPropertyLookup.containsPlaceholder(null)).isFalse();
    }

    // ---- resolveLiteral ----

    @Test
    void resolveLiteral_literalValueContainingPlaceholderText_notResolvedWhenReferenced() {
        ConfigurableEnvironment environment = env(
                Map.of(PROP, "${JWT_SECRET}"), Map.of("JWT_SECRET", SECRET_WITH_PLACEHOLDERS));

        assertThat(RawPropertyLookup.resolveLiteral(environment, PROP)).contains(SECRET_WITH_PLACEHOLDERS);
    }

    @Test
    void resolveLiteral_plainLiteral_returnedAsIs() {
        assertThat(RawPropertyLookup.resolveLiteral(env(Map.of(PROP, "plain-value")), PROP)).contains("plain-value");
    }

    @Test
    void resolveLiteral_propertyAbsent_empty() {
        assertThat(RawPropertyLookup.resolveLiteral(env(Map.of("other", "x")), PROP)).isEmpty();
    }

    @Test
    void resolveLiteral_referencedVariableAbsentNoDefault_empty() {
        assertThat(RawPropertyLookup.resolveLiteral(env(Map.of(PROP, "${JWT_SECRET}")), PROP)).isEmpty();
    }

    @Test
    void resolveLiteral_defaultUsedWhenVariableAbsent() {
        assertThat(RawPropertyLookup.resolveLiteral(env(Map.of(PROP, "${JWT_SECRET:fallback-value}")), PROP))
                .contains("fallback-value");
    }

    @Test
    void resolveLiteral_variablePresent_winsOverDefault() {
        ConfigurableEnvironment environment = env(
                Map.of(PROP, "${JWT_SECRET:fallback-value}"), Map.of("JWT_SECRET", "a${x}b"));

        assertThat(RawPropertyLookup.resolveLiteral(environment, PROP)).contains("a${x}b");
    }

    @Test
    void resolveLiteral_defaultWithPlaceholder_resolvedBySpring() {
        ConfigurableEnvironment environment = env(Map.of(PROP, "${JWT_SECRET:${OTHER}}"), Map.of("OTHER", "other-value"));

        assertThat(RawPropertyLookup.resolveLiteral(environment, PROP)).contains("other-value");
    }

    @Test
    void resolveLiteral_complexResolvableExpression_resolved() {
        ConfigurableEnvironment environment = env(Map.of(PROP, "pre-${X}-post"), Map.of("X", "mid"));

        assertThat(RawPropertyLookup.resolveLiteral(environment, PROP)).contains("pre-mid-post");
    }

    @Test
    void resolveLiteral_complexUnresolvable_throwsNamingPropertyOnly() {
        String value = "s3cr3t-${UNDEFINED_VAR}-tail";
        ConfigurableEnvironment environment = env(Map.of(PROP, value));

        assertThatThrownBy(() -> RawPropertyLookup.resolveLiteral(environment, PROP))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .hasMessageContaining("'" + PROP + "'")
                .hasMessageContaining("value not shown")
                .satisfies(ex -> assertThat(ex.getMessage())
                        .doesNotContain("s3cr3t").doesNotContain("UNDEFINED_VAR").doesNotContain("tail"));
    }

    @Test
    void resolveLiteral_defaultWithUnresolvablePlaceholder_throwsWithoutValue() {
        ConfigurableEnvironment environment = env(Map.of(PROP, "${JWT_SECRET:hidden-${NOPE}}"));

        assertThatThrownBy(() -> RawPropertyLookup.resolveLiteral(environment, PROP))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .satisfies(ex -> assertThat(ex.getMessage()).contains(PROP).doesNotContain("hidden").doesNotContain("NOPE"));
    }
}

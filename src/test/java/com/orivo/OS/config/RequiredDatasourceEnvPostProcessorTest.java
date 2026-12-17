package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link RequiredDatasourceEnvPostProcessor} (BUG-052): fail fast naming missing DB variables only.
 *
 * @author Claude Code
 */
class RequiredDatasourceEnvPostProcessorTest {

    private static final String URL = "spring.datasource.url";
    private static final String USER = "spring.datasource.username";
    private static final String PASS = "spring.datasource.password";

    private static final String URL_VALUE = "jdbc:postgresql://db-host:5432/prod_db";
    private static final String USER_VALUE = "prod_user_name";
    private static final String PASS_VALUE = "Pr0d-Passw0rd-Value";

    private final RequiredDatasourceEnvPostProcessor processor = new RequiredDatasourceEnvPostProcessor();

    /** application.yml-style placeholders plus the given env vars. */
    private static ConfigurableEnvironment withEnv(Map<String, Object> envVars) {
        return RawPropertyLookupTest.env(
                Map.of(URL, "${DB_URL}", USER, "${DB_USERNAME}", PASS, "${DB_PASSWORD}"), envVars);
    }

    private static Map<String, Object> allEnv() {
        Map<String, Object> vars = new HashMap<>();
        vars.put("DB_URL", URL_VALUE);
        vars.put("DB_USERNAME", USER_VALUE);
        vars.put("DB_PASSWORD", PASS_VALUE);
        return vars;
    }

    private static Map<String, Object> allEnvExcept(String name) {
        Map<String, Object> vars = allEnv();
        vars.remove(name);
        return vars;
    }

    private static Map<String, Object> allEnvWith(String name, String value) {
        Map<String, Object> vars = allEnv();
        vars.put(name, value);
        return vars;
    }

    // ---- findMissing ----

    @Test
    void findMissing_allSet_empty() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnv()))).isEmpty();
    }

    @Test
    void findMissing_eachUnset_namedExactly() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvExcept("DB_URL")))).containsExactly("DB_URL");
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvExcept("DB_USERNAME"))))
                .containsExactly("DB_USERNAME");
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvExcept("DB_PASSWORD"))))
                .containsExactly("DB_PASSWORD");
    }

    @Test
    void findMissing_allUnset_namedInOrder() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(Map.of())))
                .containsExactly("DB_URL", "DB_USERNAME", "DB_PASSWORD");
    }

    @Test
    void findMissing_blankUrlOrUsername_reported() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvWith("DB_URL", "  "))))
                .containsExactly("DB_URL");
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvWith("DB_USERNAME", ""))))
                .containsExactly("DB_USERNAME");
    }

    @Test
    void findMissing_emptyPassword_allowed() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(withEnv(allEnvWith("DB_PASSWORD", "")))).isEmpty();
    }

    @Test
    void findMissing_placeholdersWithDefaults_pass() {
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(Map.of(
                URL, "${DB_URL:jdbc:postgresql://localhost:5432/os_db}",
                USER, "${DB_USERNAME:postgres}",
                PASS, "${DB_PASSWORD:}"));

        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(environment)).isEmpty();
    }

    @Test
    void findMissing_literalValues_pass() {
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(Map.of(URL, URL_VALUE, USER, USER_VALUE, PASS, ""));

        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(environment)).isEmpty();
    }

    @Test
    void findMissing_literalBlankUrl_reportsPropertyName() {
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(Map.of(URL, " ", USER, USER_VALUE, PASS, PASS_VALUE));

        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(environment)).containsExactly(URL);
    }

    @Test
    void findMissing_propertiesAbsent_notReported() {
        assertThat(RequiredDatasourceEnvPostProcessor.findMissing(RawPropertyLookupTest.env(Map.of("other", "x"))))
                .isEmpty();
    }

    // ---- messageFor ----

    @Test
    void messageFor_namesOnly() {
        String message = RequiredDatasourceEnvPostProcessor.messageFor(List.of("DB_URL", "DB_PASSWORD"));

        assertThat(message).startsWith("Missing required environment variable(s): DB_URL, DB_PASSWORD.");
        assertThat(message).doesNotContain("DB_USERNAME");
    }

    // ---- postProcessEnvironment ----

    @Test
    void postProcessEnvironment_missing_throwsNamingVariablesWithoutValues() {
        ConfigurableEnvironment environment = withEnv(allEnvExcept("DB_USERNAME"));

        assertThatThrownBy(() -> processor.postProcessEnvironment(environment, mock(SpringApplication.class)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Missing required environment variable(s): DB_USERNAME.")
                .satisfies(ex -> assertThat(ex.getMessage())
                        .doesNotContain(URL_VALUE).doesNotContain(PASS_VALUE)
                        .doesNotContain("DB_URL").doesNotContain("DB_PASSWORD"));
    }

    @Test
    void postProcessEnvironment_urlAndPasswordMissing_namesExactlyThose() {
        Map<String, Object> vars = new HashMap<>();
        vars.put("DB_USERNAME", USER_VALUE);

        assertThatThrownBy(() -> processor.postProcessEnvironment(withEnv(vars), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Missing required environment variable(s): DB_URL, DB_PASSWORD.")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(USER_VALUE).doesNotContain("DB_USERNAME"));
    }

    @Test
    void postProcessEnvironment_allSet_noThrow() {
        assertDoesNotThrow(() -> processor.postProcessEnvironment(withEnv(allEnv()), null));
    }

    @Test
    void postProcessEnvironment_valueContainingPlaceholderText_notResolvedNorPrinted() {
        Map<String, Object> vars = allEnvWith("DB_PASSWORD", "pw-${not_defined}");

        assertDoesNotThrow(() -> processor.postProcessEnvironment(withEnv(vars), null));
    }

    @Test
    void getOrder_lowestPrecedence() {
        assertThat(processor.getOrder()).isEqualTo(Ordered.LOWEST_PRECEDENCE);
    }

    @Test
    void registeredInSpringFactories() throws IOException {
        // main and test both ship META-INF/spring.factories: check every copy on the classpath
        StringBuilder all = new StringBuilder();
        Enumeration<URL> urls = getClass().getClassLoader().getResources("META-INF/spring.factories");
        while (urls.hasMoreElements()) {
            try (InputStream in = urls.nextElement().openStream()) {
                all.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            }
        }

        assertThat(all.toString()).contains("org.springframework.boot.EnvironmentPostProcessor=")
                .contains(RequiredDatasourceEnvPostProcessor.class.getName());
    }
}

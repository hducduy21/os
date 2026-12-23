package com.orivo.OS.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static check (US-8): the committed {@code application.yml} holds no secret or credential literals;
 * every secret-like key must be an environment placeholder with no default value.
 *
 * @author Claude Code
 */
class ApplicationYmlNoSecretsTest {

    private static final Pattern SECRET_KEY = Pattern.compile(
            "^\\s*(secret|secret-key|client-secret|password|api-key|checksum-key|access-key)\\s*:\\s*(.*?)\\s*$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern PLACEHOLDER_NO_DEFAULT = Pattern.compile("^\\$\\{[A-Z0-9_]+}$");

    /** Optional secrets: an empty default (no literal) means the key is derived from JWT_SECRET (US-119). */
    private static final Set<String> OPTIONAL_SECRETS = Set.of("${APP_SIGN_CODE_SECRET:}");

    private static List<String> lines() throws IOException {
        try (InputStream in = ApplicationYmlNoSecretsTest.class.getResourceAsStream("/application.yml")) {
            assertThat(in).as("application.yml on classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    @Test
    void secretLikeKeys_areEnvPlaceholdersWithoutDefaults() throws IOException {
        int checked = 0;
        for (String line : lines()) {
            if (line.trim().startsWith("#")) {
                continue;
            }
            Matcher m = SECRET_KEY.matcher(line);
            if (m.matches()) {
                if (OPTIONAL_SECRETS.contains(m.group(2))) {
                    continue;
                }
                checked++;
                assertThat(m.group(2)).as("value of line: %s", line.trim()).matches(PLACEHOLDER_NO_DEFAULT);
            }
        }
        assertThat(checked).as("secret-like keys found (jwt, db password, google, r2)").isGreaterThanOrEqualTo(4);
    }

    @Test
    void datasourceCredentials_haveNoDefaults() throws IOException {
        String yml = String.join("\n", lines());

        assertThat(yml).contains("url: ${DB_URL}", "username: ${DB_USERNAME}", "password: ${DB_PASSWORD}");
        assertThat(yml).contains("secret: ${JWT_SECRET}");
        assertThat(yml).doesNotContain("${JWT_SECRET:").doesNotContain("${DB_PASSWORD:");
    }

    @Test
    void showSql_isOffInDefaultProfile() throws IOException {
        assertThat(String.join("\n", lines())).contains("show-sql: false").doesNotContain("show-sql: true");
    }
}

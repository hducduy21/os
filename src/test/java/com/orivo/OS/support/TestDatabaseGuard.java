package com.orivo.OS.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Safety net for every Spring test context: refuses to start when the resolved datasource
 * points at the dev database ({@code os_db}) or at any database whose name does not contain
 * {@code test}. Runs before any bean (DataSource, Liquibase) is created, so no connection is
 * ever opened to a forbidden database. Registered globally via
 * {@code src/test/resources/META-INF/spring.factories}.
 *
 * @author Claude Code
 */
public class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    /** Dev database name that tests must never touch. */
    public static final String FORBIDDEN_DB = "os_db";

    private static final Pattern DB_NAME = Pattern.compile("^jdbc:[a-z0-9]+:(?://[^/]*/)?([^;?/:]+)");

    /**
     * Validates {@code spring.datasource.url} before the context is refreshed.
     *
     * @param context the context being initialized
     * @throws IllegalStateException if the URL targets a non-test or the dev database
     */
    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String url = context.getEnvironment().getProperty("spring.datasource.url");
        check(url);
    }

    /**
     * Checks a JDBC URL against the test-database rules.
     *
     * @param url the JDBC URL (may be null)
     * @throws IllegalStateException if the URL is missing, targets {@code os_db} or a non-test database
     */
    public static void check(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("TestDatabaseGuard: spring.datasource.url is not set; activate profile 'test'");
        }
        Matcher m = DB_NAME.matcher(url.trim());
        String dbName = m.find() ? m.group(1).toLowerCase(Locale.ROOT) : "";
        if (dbName.equals(FORBIDDEN_DB) || !dbName.contains("test")) {
            throw new IllegalStateException("TestDatabaseGuard: refusing to run tests against database '"
                    + dbName + "' (" + url + "); use the isolated test DB (profile 'test')");
        }
    }
}

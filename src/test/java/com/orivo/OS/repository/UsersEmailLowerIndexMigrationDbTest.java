package com.orivo.OS.repository;

import com.orivo.OS.support.TestDatabaseGuard;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.LiquibaseException;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests for migration 049 ({@code ux_users_email_lower} and its duplicate guard). Only the
 * 049 changelog runs, against a minimal {@code users} table in a scratch schema of the throwaway test
 * DB, so duplicate rows can be seeded without touching the schema used by the other database tests.
 *
 * @author Claude Code
 */
class UsersEmailLowerIndexMigrationDbTest {

    private static final String CHANGELOG = "db/changelog/migrations/049-users-email-lower-unique.xml";
    private static final String INDEX = "ux_users_email_lower";

    private final String url = env("OS_TEST_DB_URL", "jdbc:postgresql://localhost:55433/os_test_db");
    private final String username = env("OS_TEST_DB_USERNAME", "postgres");
    private final String password = env("OS_TEST_DB_PASSWORD", "postgres");
    private final String schema = "mig049_" + UUID.randomUUID().toString().replace("-", "");

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabaseGuard.check(url);
        execute("CREATE SCHEMA " + schema);
        execute("CREATE TABLE users (email VARCHAR(255) NOT NULL UNIQUE)");
    }

    @AfterEach
    void tearDown() throws SQLException {
        execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void update_noDuplicates_createsUniqueIndexAndKeepsData() throws Exception {
        execute("INSERT INTO users (email) VALUES ('Alice@example.test'), ('bob@example.test')");

        migrate();

        assertThat(indexCount()).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM users WHERE email = 'Alice@example.test'")).isEqualTo(1);
        assertThatThrownBy(() -> execute("INSERT INTO users (email) VALUES ('ALICE@example.test')"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining(INDEX);
    }

    @Test
    void update_caseInsensitiveDuplicates_raisesAndChangesNothing() throws Exception {
        execute("INSERT INTO users (email) VALUES ('qa.dup@example.test'), ('QA.DUP@example.test'), "
                + "('x@example.test'), ('X@example.test'), ('solo@example.test')");

        assertThatThrownBy(this::migrate)
                .isInstanceOf(LiquibaseException.class)
                .hasStackTraceContaining("users has 2 case-insensitive duplicate email(s)")
                .satisfies(e -> assertThat(stackMessages(e)).doesNotContainIgnoringCase("@example.test"));

        assertThat(indexCount()).isZero();
        assertThat(count("SELECT COUNT(*) FROM users")).isEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM databasechangelog")).isZero();
    }

    @Test
    void update_afterDuplicatesResolved_succeeds() throws Exception {
        execute("INSERT INTO users (email) VALUES ('qa.dup@example.test'), ('QA.DUP@example.test')");
        assertThatThrownBy(this::migrate).isInstanceOf(LiquibaseException.class);

        execute("DELETE FROM users WHERE email = 'QA.DUP@example.test'");
        migrate();

        assertThat(indexCount()).isEqualTo(1);
    }

    @Test
    void update_indexAlreadyPresent_isMarkedRan() throws Exception {
        execute("CREATE UNIQUE INDEX " + INDEX + " ON users (lower(email))");

        migrate();

        assertThat(indexCount()).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM databasechangelog WHERE exectype = 'MARK_RAN'")).isEqualTo(1);
    }

    @Test
    void rollback_dropsIndex() throws Exception {
        migrate();

        withLiquibase(liquibase -> liquibase.rollback(1, ""));

        assertThat(indexCount()).isZero();
    }

    private void migrate() throws Exception {
        withLiquibase(liquibase -> liquibase.update(""));
    }

    private void withLiquibase(LiquibaseAction action) throws Exception {
        Connection connection = connect();
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        try (Liquibase liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database)) {
            action.run(liquibase);
        }
    }

    private Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(url, username, password);
        connection.setSchema(schema);
        return connection;
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private long count(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        }
    }

    private long indexCount() throws SQLException {
        return count("SELECT COUNT(*) FROM pg_indexes WHERE schemaname = '" + schema
                + "' AND indexname = '" + INDEX + "'");
    }

    private static String stackMessages(Throwable error) {
        StringBuilder messages = new StringBuilder();
        for (Throwable t = error; t != null; t = t.getCause()) {
            messages.append(t.getMessage()).append('\n');
        }
        return messages.toString();
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @FunctionalInterface
    private interface LiquibaseAction {
        void run(Liquibase liquibase) throws LiquibaseException;
    }
}

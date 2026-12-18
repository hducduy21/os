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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests for migrations 061 and 062 (step replaces stage, US-67, SD-epic-3 §23.5). Only those two
 * changelogs run, against minimal tables in a scratch schema of the throwaway test DB.
 *
 * @author Claude Code
 */
class ProjectStepMigrationDbTest {

    private static final String CHANGELOG = "db/changelog-test/us67-master.xml";

    private final String url = env("OS_TEST_DB_URL", "jdbc:postgresql://localhost:55433/os_test_db");
    private final String username = env("OS_TEST_DB_USERNAME", "postgres");
    private final String password = env("OS_TEST_DB_PASSWORD", "postgres");
    private final String schema = "mig061_" + UUID.randomUUID().toString().replace("-", "");

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabaseGuard.check(url);
        execute("CREATE SCHEMA " + schema);
        execute("CREATE TABLE projects (id INT PRIMARY KEY, stage VARCHAR(50) NOT NULL, step VARCHAR(60), "
                + "status VARCHAR(20), orivo_signed_at TIMESTAMP)");
        execute("CREATE TABLE change_requests (id INT PRIMARY KEY, stage VARCHAR(50) NOT NULL, "
                + "step VARCHAR(60) NOT NULL, status VARCHAR(20))");
    }

    @AfterEach
    void tearDown() throws SQLException {
        execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void update_mapsEveryStageAndStepAndDropsStage() throws Exception {
        seed();

        migrate();

        assertThat(steps("projects")).isEqualTo("1=REQUIREMENT_ANALYSIS,2=REQUIREMENT_ANALYSIS,"
                + "3=CONFIRM_PRICE_ESTIMATING,4=CONFIRM_PRICE_WAITING_CONFIRMATION,"
                + "5=CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION,6=BUILD,7=BUILD,8=HANDOVER,9=BUILD");
        assertThat(steps("change_requests")).isEqualTo("1=CONFIRM_PRICE_WAITING_CONFIRMATION,"
                + "2=CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,3=BUILD,4=REQUIREMENT_ANALYSIS");
        assertThat(value("SELECT string_agg(status, ',' ORDER BY id) FROM projects WHERE id IN (4, 7, 8)"))
                .isEqualTo("CANCELLED,COMPLETED,COMPLETED");
        assertThat(stageColumns()).isEqualTo("0");
    }

    @Test
    void update_projectStepBecomesNotNullWithDefault() throws Exception {
        migrate();

        execute("INSERT INTO projects (id) VALUES (100)");

        assertThat(value("SELECT step FROM projects WHERE id = 100")).isEqualTo("REQUIREMENT_ANALYSIS");
        assertThatThrownBy(() -> execute("INSERT INTO projects (id, step) VALUES (101, NULL)"))
                .isInstanceOf(SQLException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "projects, REQUIREMENTS, CONFIRM_PRICE_ESTIMATING",
            "projects, CONFIRM, REQUIREMENT_ANALYSIS",
            "projects, CONFIRM, CONFIRM_CONTRACT_SIGNED",
            "projects, CONFIRM, CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN",
            "change_requests, REQUIREMENTS, CONFIRM_PRICE_ESTIMATING",
            "change_requests, CONFIRM, CONFIRM_CONTRACT_SIGNED"
    })
    void update_inconsistentRow_guardRaisesAndChangesNothing(String table, String stage, String step)
            throws Exception {
        seed();
        execute("INSERT INTO " + table + " (id, stage, step) VALUES (50, '" + stage + "', '" + step + "')");

        assertThatThrownBy(this::migrate)
                .isInstanceOf(LiquibaseException.class)
                .hasStackTraceContaining("have a step inconsistent with their stage");

        assertThat(value("SELECT coalesce(step, 'null') FROM projects WHERE id = 1")).isEqualTo("null");
        assertThat(value("SELECT step FROM projects WHERE id = 6")).isEqualTo("CONFIRM_CONTRACT_SIGNED");
        assertThat(value("SELECT step FROM change_requests WHERE id = 3")).isEqualTo("CONFIRM_CONTRACT_SIGNED");
        assertThat(stageColumns()).isEqualTo("2");
    }

    @Test
    void update_stageColumnsAlreadyGone_isMarkedRan() throws Exception {
        seed();
        migrate();
        execute("DELETE FROM databasechangelog");

        migrate();

        assertThat(value("SELECT string_agg(DISTINCT exectype, ',') FROM databasechangelog"))
                .isEqualTo("MARK_RAN");
    }

    @Test
    void rollback_restoresStageAndOldSteps() throws Exception {
        seed();
        migrate();

        withLiquibase(liquibase -> liquibase.rollback(3, ""));

        assertThat(value("SELECT string_agg(stage, ',' ORDER BY id) FROM projects")).isEqualTo(
                "REQUIREMENTS,REQUIREMENTS,CONFIRM,CONFIRM,CONFIRM,BUILD,BUILD,HANDOVER,BUILD");
        assertThat(value("SELECT string_agg(stage, ',' ORDER BY id) FROM change_requests"))
                .isEqualTo("CONFIRM,CONFIRM,BUILD,REQUIREMENTS");
        // signed BUILD project keeps the signed step, unsigned BUILD and HANDOVER had no step
        assertThat(value("SELECT string_agg(id || '=' || coalesce(step, 'null'), ',' ORDER BY id) "
                + "FROM projects WHERE id >= 6")).isEqualTo("6=CONFIRM_CONTRACT_SIGNED,7=null,8=null,9=null");
        assertThat(value("SELECT step FROM change_requests WHERE id = 3")).isEqualTo("CONFIRM_CONTRACT_SIGNED");
        execute("INSERT INTO projects (id, stage, step) VALUES (100, 'BUILD', NULL)");
    }

    private void seed() throws SQLException {
        execute("INSERT INTO projects VALUES "
                + "(1, 'REQUIREMENTS', NULL, 'ACTIVE', NULL),"
                + "(2, 'REQUIREMENTS', 'REQUIREMENT_ANALYSIS', 'ACTIVE', NULL),"
                + "(3, 'CONFIRM', NULL, 'ACTIVE', NULL),"
                + "(4, 'CONFIRM', 'CONFIRM_PRICE_WAITING_CONFIRMATION', 'CANCELLED', NULL),"
                + "(5, 'CONFIRM', 'CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION', 'ACTIVE', NULL),"
                + "(6, 'BUILD', 'CONFIRM_CONTRACT_SIGNED', 'ACTIVE', '2026-12-01 00:00:00'),"
                + "(7, 'BUILD', NULL, 'COMPLETED', NULL),"
                + "(8, 'HANDOVER', NULL, 'COMPLETED', NULL),"
                + "(9, 'BUILD', 'CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN', 'ACTIVE', NULL)");
        execute("INSERT INTO change_requests VALUES "
                + "(1, 'CONFIRM', 'CONFIRM_PRICE_WAITING_CONFIRMATION', 'REJECTED'),"
                + "(2, 'CONFIRM', 'CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN', 'CANCELLED'),"
                + "(3, 'BUILD', 'CONFIRM_CONTRACT_SIGNED', 'ACTIVE'),"
                + "(4, 'REQUIREMENTS', 'REQUIREMENT_ANALYSIS', 'ACTIVE')");
    }

    private String steps(String table) throws SQLException {
        return value("SELECT string_agg(id || '=' || step, ',' ORDER BY id) FROM " + table);
    }

    private String stageColumns() throws SQLException {
        return value("SELECT count(*) FROM information_schema.columns WHERE table_schema = '" + schema
                + "' AND column_name = 'stage'");
    }

    private void migrate() throws Exception {
        withLiquibase(liquibase -> liquibase.update(""));
    }

    private void withLiquibase(LiquibaseAction action) throws Exception {
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connect()));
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

    private String value(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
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

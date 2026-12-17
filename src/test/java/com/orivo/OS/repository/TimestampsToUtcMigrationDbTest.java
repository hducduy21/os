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
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests for migration 050 (timestamps to UTC, SD-epic-3 §21.3/§21.4/§21.7). Only the 050
 * changelog runs, against minimal tables holding the converted columns, in a scratch schema of the
 * throwaway test DB.
 *
 * @author Claude Code
 */
class TimestampsToUtcMigrationDbTest {

    private static final String CHANGELOG = "db/changelog/migrations/050-timestamps-to-utc.xml";
    private static final String VN = "Asia/Ho_Chi_Minh";

    /** Columns written in Vietnam time by the old code. */
    private static final List<String> VN_COLUMNS = List.of(
            "contracts.created_at", "contracts.generated_at", "contracts.signer_info_submitted_at",
            "projects.customer_signed_at");
    /** Columns written in the old JVM default zone. */
    private static final List<String> JVM_COLUMNS = List.of(
            "users.created_at", "users.updated_at", "users.privacy_policy_accepted_at",
            "projects.created_at", "projects.updated_at", "projects.identity_verified_at", "projects.fis_signed_at",
            "invoices.paid_at", "invoices.due_at", "invoices.payos_expired_at", "invoices.created_at",
            "notifications.created_at", "project_activities.created_at", "project_references.created_at",
            "chat_channels.created_at", "chat_messages.created_at",
            "chat_channel_members.joined_at", "chat_channel_members.last_read_at",
            "contracts.updated_at");

    private static final String WALL = "2026-12-05 10:00:00";
    private static final String WALL_MINUS_7 = "2026-12-05 03:00:00";

    private final String url = env("OS_TEST_DB_URL", "jdbc:postgresql://localhost:55433/os_test_db");
    private final String username = env("OS_TEST_DB_USERNAME", "postgres");
    private final String password = env("OS_TEST_DB_PASSWORD", "postgres");
    private final String schema = "mig050_" + UUID.randomUUID().toString().replace("-", "");

    /** JVM zone the seeded rows were written in. */
    private String seedZone = "UTC";

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabaseGuard.check(url);
        execute("CREATE SCHEMA " + schema);
        execute("CREATE TABLE users (id INT, created_at TIMESTAMP, updated_at TIMESTAMP, "
                + "privacy_policy_accepted_at TIMESTAMP, signer_info JSONB)");
        execute("CREATE TABLE projects (id INT, created_at TIMESTAMP, updated_at TIMESTAMP, "
                + "identity_verified_at TIMESTAMP, fis_signed_at TIMESTAMP, customer_signed_at TIMESTAMP, "
                + "due_date DATE)");
        execute("CREATE TABLE contracts (id INT, project_id INT, created_at TIMESTAMP, updated_at TIMESTAMP, "
                + "generated_at TIMESTAMP, signer_info_submitted_at TIMESTAMP, signer_info JSONB, sign_date DATE)");
        execute("CREATE TABLE invoices (paid_at TIMESTAMP, due_at TIMESTAMP, payos_expired_at TIMESTAMP, "
                + "created_at TIMESTAMP)");
        for (String table : List.of("notifications", "project_activities", "project_references",
                "chat_channels", "chat_messages")) {
            execute("CREATE TABLE " + table + " (created_at TIMESTAMP)");
        }
        execute("CREATE TABLE chat_channel_members (joined_at TIMESTAMP, last_read_at TIMESTAMP)");
    }

    @AfterEach
    void tearDown() throws SQLException {
        execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void update_legacyUtc_shiftsOnlyVietnamGroup() throws Exception {
        seed("UTC");

        migrate("UTC", "on");

        assertColumns(VN_COLUMNS, WALL_MINUS_7);
        assertColumns(JVM_COLUMNS, WALL);
        assertSignerInfoAndDates("2026-12-05T03:00:00.000000");
        assertSettings("UTC");
    }

    @Test
    void update_legacyVietnam_shiftsBothGroups() throws Exception {
        seed(VN);

        migrate(VN, "on");

        assertColumns(VN_COLUMNS, WALL_MINUS_7);
        assertColumns(JVM_COLUMNS, WALL_MINUS_7);
        assertSignerInfoAndDates("2026-12-05T03:00:00.000000");
        assertSettings(VN);
    }

    @Test
    void update_nullValuesAndMissingSignerInfo_stayNull() throws Exception {
        execute("INSERT INTO users (id) VALUES (1)");
        execute("INSERT INTO contracts (id, signer_info) VALUES (1, '{\"name\": \"A\"}')");

        migrate(VN, "on");

        assertThat(value("SELECT coalesce(created_at::text, 'null') || coalesce(signer_info::text, 'null') "
                + "FROM users")).isEqualTo("nullnull");
        assertThat(value("SELECT signer_info::text FROM contracts")).isEqualTo("{\"name\": \"A\"}");
    }

    @Test
    void update_secondRunAfterChangelogLost_isMarkedRanAndDoesNotShiftTwice() throws Exception {
        seed(VN);
        migrate(VN, "on");
        execute("DELETE FROM databasechangelog");

        migrate(VN, "on");

        assertThat(value("SELECT exectype FROM databasechangelog")).isEqualTo("MARK_RAN");
        assertColumns(VN_COLUMNS, WALL_MINUS_7);
        assertColumns(JVM_COLUMNS, WALL_MINUS_7);
        assertThat(value("SELECT count(*) FROM schema_settings")).isEqualTo("3");
    }

    @Test
    void update_laterStartWithOtherZone_passesChecksumAndChangesNothing() throws Exception {
        seed("UTC");
        migrate("UTC", "on");

        migrate(VN, "on");

        assertColumns(VN_COLUMNS, WALL_MINUS_7);
        assertColumns(JVM_COLUMNS, WALL);
    }

    @ParameterizedTest
    // data written by a UTC JVM declared as VN, and the other way round
    @ValueSource(strings = {VN, "UTC"})
    void update_contradictingEvidence_raisesAndChangesNothing(String declared) throws Exception {
        seed(declared.equals(VN) ? "UTC" : VN);

        assertThatThrownBy(() -> migrate(declared, "on"))
                .isInstanceOf(LiquibaseException.class)
                .hasStackTraceContaining("contradicts 1 contract row(s)");

        assertUntouched();
    }

    @Test
    void update_signedContract_usesCustomerSignedAtAsEvidence() throws Exception {
        seed("UTC");
        // generated_at far off a whole hour: only customer_signed_at can contradict
        execute("UPDATE contracts SET generated_at = generated_at - interval '20 minutes'");

        assertThatThrownBy(() -> migrate(VN, "on")).hasStackTraceContaining("contradicts 1 contract row(s)");
    }

    @Test
    void update_noContractNearWholeHours_isNotEvidence() throws Exception {
        seed("UTC");
        execute("UPDATE contracts SET updated_at = updated_at + interval '30 minutes'");

        migrate(VN, "on");

        assertSettings(VN);
    }

    @Test
    void update_evidenceCheckOff_convertsDespiteContradiction() throws Exception {
        seed("UTC");

        migrate(VN, "off");

        assertColumns(JVM_COLUMNS.stream().filter(c -> !c.equals("contracts.updated_at")).toList(), WALL_MINUS_7);
        // updated_at was really written in UTC: the wrong zone shifts it, which the check would have prevented
        assertThat(value("SELECT updated_at::text FROM contracts")).isEqualTo("2026-12-04 20:00:00");
        assertSettings(VN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mars/Base", "", "+07:00", "a b"})
    void update_invalidZone_raisesAndChangesNothing(String zone) throws Exception {
        seed("UTC");

        assertThatThrownBy(() -> migrate(zone, "off"))
                .isInstanceOf(LiquibaseException.class)
                .hasStackTraceContaining("is not a valid time zone");

        assertUntouched();
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", VN})
    void rollback_restoresOriginalValues(String zone) throws Exception {
        seed(zone);
        migrate(zone, "on");

        withLiquibase(zone, "on", liquibase -> liquibase.rollback(1, ""));

        assertColumns(VN_COLUMNS, WALL);
        assertColumns(JVM_COLUMNS, WALL);
        assertSignerInfoAndDates("2026-12-05T10:00:00.000000");
        assertThat(value("SELECT coalesce(to_regclass('schema_settings')::text, 'gone')")).isEqualTo("gone");
    }

    /**
     * Seeds every converted column with the same wall time, except {@code contracts.updated_at}: it was
     * saved together with the VN value, so for a UTC JVM it is 7 h behind.
     */
    private void seed(String jvmZone) throws SQLException {
        seedZone = jvmZone;
        String ts = "'" + WALL + "'";
        String updatedAt = "'" + (jvmZone.equals(VN) ? WALL : WALL_MINUS_7) + "'";
        String signer = "'{\"name\": \"A\", \"updatedAt\": \"2026-12-05T10:00:00\"}'";
        execute("INSERT INTO users VALUES (1, " + ts + ", " + ts + ", " + ts + ", " + signer + ")");
        execute("INSERT INTO projects VALUES (1, " + ts + ", " + ts + ", " + ts + ", " + ts + ", " + ts
                + ", '2026-12-31')");
        execute("INSERT INTO contracts VALUES (1, 1, " + ts + ", " + updatedAt + ", " + ts + ", " + ts + ", "
                + signer + ", '2026-12-05')");
        execute("INSERT INTO invoices VALUES (" + ts + ", " + ts + ", " + ts + ", " + ts + ")");
        for (String table : List.of("notifications", "project_activities", "project_references",
                "chat_channels", "chat_messages")) {
            execute("INSERT INTO " + table + " VALUES (" + ts + ")");
        }
        execute("INSERT INTO chat_channel_members VALUES (" + ts + ", " + ts + ")");
    }

    private void assertColumns(List<String> columns, String expected) throws SQLException {
        List<String> actual = new ArrayList<>();
        List<String> wanted = new ArrayList<>();
        for (String column : columns) {
            String[] parts = column.split("\\.");
            actual.add(column + "=" + value("SELECT " + parts[1] + "::text FROM " + parts[0]));
            // contracts.updated_at of a UTC JVM is seeded 7 h behind and must simply stay there
            boolean utcUpdatedAt = column.equals("contracts.updated_at") && !seedZone.equals(VN);
            wanted.add(column + "=" + (utcUpdatedAt ? WALL_MINUS_7 : expected));
        }
        assertThat(actual).isEqualTo(wanted);
    }

    private void assertUntouched() throws SQLException {
        assertColumns(VN_COLUMNS, WALL);
        assertColumns(JVM_COLUMNS, WALL);
        assertSignerInfoAndDates("2026-12-05T10:00:00");
        assertThat(value("SELECT coalesce(to_regclass('schema_settings')::text, 'gone')")).isEqualTo("gone");
        assertThat(value("SELECT count(*) FROM databasechangelog")).isEqualTo("0");
    }

    private void assertSignerInfoAndDates(String updatedAt) throws SQLException {
        assertThat(value("SELECT signer_info ->> 'updatedAt' FROM users")).isEqualTo(updatedAt);
        assertThat(value("SELECT signer_info ->> 'updatedAt' FROM contracts")).isEqualTo(updatedAt);
        assertThat(value("SELECT signer_info ->> 'name' FROM contracts")).isEqualTo("A");
        assertThat(value("SELECT due_date::text FROM projects")).isEqualTo("2026-12-31");
        assertThat(value("SELECT sign_date::text FROM contracts")).isEqualTo("2026-12-05");
    }

    private void assertSettings(String legacyZone) throws SQLException {
        assertThat(value("SELECT string_agg(key || '=' || value, ',' ORDER BY key) FROM schema_settings"))
                .isEqualTo("timestamp_legacy_contract_zone=" + VN + ",timestamp_legacy_jvm_zone=" + legacyZone
                        + ",timestamp_storage_zone=UTC");
    }

    private void migrate(String legacyZone, String evidenceCheck) throws Exception {
        withLiquibase(legacyZone, evidenceCheck, liquibase -> liquibase.update(""));
    }

    private void withLiquibase(String legacyZone, String evidenceCheck, LiquibaseAction action) throws Exception {
        Connection connection = connect();
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        try (Liquibase liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database)) {
            liquibase.setChangeLogParameter("legacyZone", legacyZone);
            liquibase.setChangeLogParameter("timestampEvidenceCheck", evidenceCheck);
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

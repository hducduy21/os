package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.logging.DeferredLog;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link TimestampMigrationEnvPostProcessor} (migration 050 parameters, SD-epic-3 §21.4).
 *
 * @author Claude Code
 */
class TimestampMigrationEnvPostProcessorTest {

    private static final String ZONE = TimestampMigrationEnvPostProcessor.LEGACY_ZONE_PROPERTY;
    private static final String CHECK = TimestampMigrationEnvPostProcessor.EVIDENCE_CHECK_PROPERTY;

    private final TimestampMigrationEnvPostProcessor processor =
            new TimestampMigrationEnvPostProcessor(supplier -> new DeferredLog());

    private void process(MockEnvironment environment) {
        processor.postProcessEnvironment(environment, new SpringApplication());
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Asia/Ho_Chi_Minh", "Etc/GMT+7", "Etc/GMT-14", "America/Port-au-Prince"})
    void validateZone_zoneId_isReturnedUnchanged(String zone) {
        assertThat(TimestampMigrationEnvPostProcessor.validateZone(zone)).isEqualTo(zone);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " UTC", "UTC ", "+07:00", "UTC'; DROP TABLE users; --", "a b", "a$b"})
    void validateZone_missingOrUnsafe_isRejected(String zone) {
        assertThatThrownBy(() -> TimestampMigrationEnvPostProcessor.validateZone(zone))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_LEGACY_TIMESTAMP_ZONE");
    }

    @Test
    void validateZone_lengthBoundary() {
        assertThat(TimestampMigrationEnvPostProcessor.validateZone("a".repeat(64))).hasSize(64);
        assertThatThrownBy(() -> TimestampMigrationEnvPostProcessor.validateZone("a".repeat(65)))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"on", "off", " ON ", "Off"})
    void validateEvidenceCheck_onOrOff_isNormalised(String value) {
        assertThat(TimestampMigrationEnvPostProcessor.validateEvidenceCheck(value)).isIn("on", "off");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "true", "false", "0", "no"})
    void validateEvidenceCheck_otherValue_isRejected(String value) {
        assertThatThrownBy(() -> TimestampMigrationEnvPostProcessor.validateEvidenceCheck(value))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_TIMESTAMP_EVIDENCE_CHECK");
    }

    @Test
    void postProcess_validParameters_passes() {
        assertThatCode(() -> process(new MockEnvironment()
                .withProperty(ZONE, "Asia/Ho_Chi_Minh")
                .withProperty(CHECK, "on"))).doesNotThrowAnyException();
    }

    @Test
    void postProcess_liquibaseDisabled_isSkipped() {
        assertThatCode(() -> process(new MockEnvironment().withProperty("spring.liquibase.enabled", "false")))
                .doesNotThrowAnyException();
    }

    @Test
    void postProcess_unresolvableZonePlaceholder_isReportedAsMissing() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty(ZONE, "${APP_LEGACY_TIMESTAMP_ZONE_NOT_SET}")
                .withProperty(CHECK, "on");

        assertThatThrownBy(() -> process(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_LEGACY_TIMESTAMP_ZONE");
    }

    @Test
    void postProcess_invalidEvidenceSwitch_isRejected() {
        MockEnvironment environment = new MockEnvironment().withProperty(ZONE, "UTC").withProperty(CHECK, "maybe");

        assertThatThrownBy(() -> process(environment)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void applicationYml_usesExplicitZoneElseDetectedZone() throws IOException {
        Properties yml = applicationYml();
        MockEnvironment environment = new MockEnvironment()
                .withProperty(ZONE, yml.getProperty(ZONE))
                .withProperty("app.timestamps.detected-legacy-zone", "Asia/Ho_Chi_Minh");

        assertThat(environment.getProperty(ZONE)).isEqualTo("Asia/Ho_Chi_Minh");

        environment.setProperty("APP_LEGACY_TIMESTAMP_ZONE", "UTC");
        assertThat(environment.getProperty(ZONE)).isEqualTo("UTC");
    }

    @Test
    void registeredInSpringFactories() throws IOException {
        StringBuilder registrations = new StringBuilder();
        for (var url : Collections.list(getClass().getClassLoader().getResources("META-INF/spring.factories"))) {
            try (var in = url.openStream()) {
                registrations.append(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }

        assertThat(registrations).contains(TimestampMigrationEnvPostProcessor.class.getName());
        assertThat(processor.getOrder()).isEqualTo(Ordered.LOWEST_PRECEDENCE);
    }

    private static Properties applicationYml() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yml"));
        return factory.getObject();
    }
}

package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link JwtService#setEnvironment(Environment)} (BUG-051): the secret is read literally
 * and never appears in exception messages or logs.
 *
 * @author Claude Code
 */
@ExtendWith(OutputCaptureExtension.class)
class JwtServiceEnvironmentTest {

    private static final String SECRET_WITH_PLACEHOLDERS =
            "abc${x}def${JWT_SECRET}ghi-0123456789-0123456789-0123456789-0123456789-0123456789-xyz";

    private static String secretOf(JwtService service) {
        return (String) org.springframework.test.util.ReflectionTestUtils.getField(service, "jwtSecret");
    }

    @Test
    void setEnvironment_secretWithPlaceholders_usedLiterallyAndValid(CapturedOutput output) {
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(
                Map.of(JwtService.SECRET_PROPERTY, "${JWT_SECRET}"), Map.of("JWT_SECRET", SECRET_WITH_PLACEHOLDERS));
        JwtService service = new JwtService();

        service.setEnvironment(environment);

        assertThat(secretOf(service)).isEqualTo(SECRET_WITH_PLACEHOLDERS);
        assertDoesNotThrow(service::validateSecret);
        assertThat(output.getAll()).doesNotContain(SECRET_WITH_PLACEHOLDERS);
    }

    @Test
    void setEnvironment_literalSecretWithPlaceholders_usedLiterally() {
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(
                Map.of(JwtService.SECRET_PROPERTY, "${JWT_SECRET}"), Map.of("JWT_SECRET", "a${x}" + "b".repeat(70)));
        JwtService service = new JwtService();

        service.setEnvironment(environment);

        assertThat(secretOf(service)).isEqualTo("a${x}" + "b".repeat(70));
    }

    @Test
    void setEnvironment_defaultFollowedOneLevel() {
        String fallback = "d".repeat(64);
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(
                Map.of(JwtService.SECRET_PROPERTY, "${JWT_SECRET:" + fallback + "}"));
        JwtService service = new JwtService();

        service.setEnvironment(environment);

        assertThat(secretOf(service)).isEqualTo(fallback);
        assertDoesNotThrow(service::validateSecret);
    }

    @Test
    void setEnvironment_missingSecret_validateSecretThrows() {
        JwtService service = new JwtService();
        service.setEnvironment(RawPropertyLookupTest.env(Map.of(JwtService.SECRET_PROPERTY, "${JWT_SECRET}")));

        assertThat(secretOf(service)).isNull();
        assertThatThrownBy(service::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(JwtService.SECRET_TOO_SHORT_MESSAGE);
    }

    @Test
    void setEnvironment_shortSecretWithPlaceholder_failsWith64CharMessageWithoutPrintingIt(CapturedOutput output) {
        String shortSecret = "short-${x}-secret";
        JwtService service = new JwtService();
        service.setEnvironment(RawPropertyLookupTest.env(
                Map.of(JwtService.SECRET_PROPERTY, "${JWT_SECRET}"), Map.of("JWT_SECRET", shortSecret)));

        assertThatThrownBy(service::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("JWT_SECRET must be at least 64 characters");
        assertThat(output.getAll()).doesNotContain(shortSecret);
    }

    @Test
    void setEnvironment_unresolvableExpression_throwsNamingPropertyOnly(CapturedOutput output) {
        String value = "leaky-${NOT_DEFINED}-" + "z".repeat(64);
        JwtService service = new JwtService();
        ConfigurableEnvironment environment = RawPropertyLookupTest.env(Map.of(JwtService.SECRET_PROPERTY, value));

        assertThatThrownBy(() -> service.setEnvironment(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .satisfies(ex -> assertThat(ex.getMessage())
                        .contains(JwtService.SECRET_PROPERTY).doesNotContain("leaky").doesNotContain("zzzz"));
        assertThat(output.getAll()).doesNotContain("leaky");
    }

    @Test
    void setEnvironment_nonConfigurableEnvironment_readsProperty() {
        Environment environment = mock(Environment.class);
        when(environment.getProperty(JwtService.SECRET_PROPERTY)).thenReturn("e".repeat(64));
        JwtService service = new JwtService();

        service.setEnvironment(environment);

        assertThat(secretOf(service)).isEqualTo("e".repeat(64));
        assertDoesNotThrow(service::validateSecret);
    }

    @Test
    void setEnvironment_nonConfigurableEnvironmentFailure_dropsMessageAndCause() {
        Environment environment = mock(Environment.class);
        when(environment.getProperty(JwtService.SECRET_PROPERTY))
                .thenThrow(new IllegalArgumentException("Could not resolve placeholder in value \"top-secret-value\""));
        JwtService service = new JwtService();

        assertThatThrownBy(() -> service.setEnvironment(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasNoCause()
                .satisfies(ex -> assertThat(ex.getMessage())
                        .contains(JwtService.SECRET_PROPERTY).doesNotContain("top-secret-value"));
    }
}

package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.enums.EmailLanguage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link SignCodeEmailRenderer} (US-119), with the real message bundles.
 *
 * @author Claude Code
 */
class SignCodeEmailRendererTest {

    private final SignCodeEmailRenderer renderer =
            new SignCodeEmailRenderer(new NotificationMessages(), portalLinks());

    @ParameterizedTest
    @EnumSource(EmailLanguage.class)
    void render_codeInTheBodyNeverInTheSubject(EmailLanguage language) {
        RenderedEmail email = renderer.render(issued(language, "Shop <b>"));

        assertThat(email.subject()).isNotBlank().doesNotContain("012345");
        assertThat(email.bodyText()).contains("012345", "Shop <b>").doesNotContain("{", "email.CONTRACT");
        assertThat(email.bodyHtml()).contains("012345", "Shop &lt;b&gt;").doesNotContain("Shop <b>");
    }

    @Test
    void render_languagesDifferAndNullFallsBackToDefault() {
        assertThat(renderer.render(issued(EmailLanguage.VI, "Shop")).subject())
                .isNotEqualTo(renderer.render(issued(EmailLanguage.EN, "Shop")).subject());
        assertThat(renderer.render(issued(null, "Shop")))
                .isEqualTo(renderer.render(issued(EmailLanguage.DEFAULT, "Shop")));
    }

    @Test
    void render_appendix_namesTheChangeRequestAndLinksToIt() {
        UUID crId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        IssuedSignCode code = new IssuedSignCode(UUID.randomUUID(), "012345", "owner@example.com", EmailLanguage.EN,
                UUID.fromString("00000000-0000-0000-0000-000000000001"), "Shop", crId, "CR-07",
                LocalDateTime.of(2026, 1, 1, 0, 10), LocalDateTime.of(2026, 1, 1, 0, 1));

        var email = renderer.render(code);

        assertThat(email.subject()).containsIgnoringCase("appendix").doesNotContain("012345", "{");
        assertThat(email.bodyText()).contains("012345", "CR-07", crId.toString())
                .doesNotContain("{", "email.APPENDIX");
    }

    private static IssuedSignCode issued(EmailLanguage language, String projectName) {
        return new IssuedSignCode(UUID.randomUUID(), "012345", "owner@example.com", language,
                UUID.fromString("00000000-0000-0000-0000-000000000001"), projectName, null, null,
                LocalDateTime.of(2026, 1, 1, 0, 10), LocalDateTime.of(2026, 1, 1, 0, 1));
    }

    private static PortalLinks portalLinks() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl("https://portal.example.com");
        return new PortalLinks(properties);
    }
}

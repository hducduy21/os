package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.NotificationLinkTarget;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link PortalLinks}.
 *
 * @author Claude Code
 */
class PortalLinksTest {

    private static final String BASE = "https://p.example.com";

    @Test
    void forTarget_allTargets() {
        UUID id = UUID.randomUUID();
        PortalLinks links = links(BASE + "//");

        assertThat(links.forTarget(NotificationLinkTarget.CUSTOMER_PROJECT, id)).isEqualTo(BASE + "/app/projects/" + id);
        assertThat(links.forTarget(NotificationLinkTarget.CUSTOMER_PAYMENTS, null)).isEqualTo(BASE + "/app/payments");
        assertThat(links.forTarget(NotificationLinkTarget.ADMIN_PROJECT, id)).isEqualTo(BASE + "/admin/projects/" + id);
        assertThat(links.forTarget(NotificationLinkTarget.ADMIN_PAYMENTS, id)).isEqualTo(BASE + "/admin/payments");
    }

    @Test
    void forTarget_projectTargetWithoutId_fallsBackToRoot() {
        assertThat(links(BASE).forTarget(NotificationLinkTarget.CUSTOMER_PROJECT, null)).isEqualTo(BASE + "/");
        assertThat(links(BASE).forTarget(NotificationLinkTarget.ADMIN_PROJECT, null)).isEqualTo(BASE + "/");
    }

    @Test
    void preferences_perAudience() {
        assertThat(links(BASE).preferences(NotificationAudience.OWNER))
                .isEqualTo(BASE + "/app/settings?tab=notifications");
        assertThat(links(BASE).preferences(NotificationAudience.ADMINS)).isEqualTo(BASE + "/admin/settings");
    }

    @Test
    void chat_perAudienceOpensTheConversation() {
        UUID id = UUID.randomUUID();

        assertThat(links(BASE).chat(NotificationAudience.OWNER, id)).isEqualTo(BASE + "/app/messages?channel=" + id);
        assertThat(links(BASE).chat(NotificationAudience.ADMINS, id))
                .isEqualTo(BASE + "/admin/messages?channel=" + id);
    }

    @Test
    void chat_withoutChannel_opensTheChatPage() {
        assertThat(links(BASE).chat(NotificationAudience.OWNER, null)).isEqualTo(BASE + "/app/messages");
        assertThat(links(BASE).chat(NotificationAudience.ADMINS, null)).isEqualTo(BASE + "/admin/messages");
    }

    @Test
    void blankBaseUrl_usesLocalDefault() {
        assertThat(links(" ").root()).isEqualTo("http://localhost:5173/");
    }

    private static PortalLinks links(String baseUrl) {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl(baseUrl);
        return new PortalLinks(properties);
    }
}

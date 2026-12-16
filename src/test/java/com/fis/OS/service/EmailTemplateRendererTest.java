package com.fis.OS.service;

import com.fis.OS.config.PortalProperties;
import com.fis.OS.entity.enums.BudgetCurrency;
import com.fis.OS.entity.enums.EmailLanguage;
import com.fis.OS.entity.enums.NotificationType;
import com.fis.OS.entity.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link EmailTemplateRenderer} and {@link EmailLayout} with the real message bundles.
 *
 * @author Claude Code
 */
class EmailTemplateRendererTest {

    private final NotificationMessages messages = new NotificationMessages();
    private final NotificationContentRenderer contentRenderer = new NotificationContentRenderer(messages);
    private final EmailTemplateRenderer renderer =
            new EmailTemplateRenderer(messages, contentRenderer, new PortalLinks(properties()));

    private final UUID projectId = UUID.randomUUID();

    @Test
    void render_hostileUserValues_areEscapedInHtmlOnly() {
        String project = "<script>alert(1)</script> \"A&B\"";
        RenderedEmail email = render(NotificationType.CONTRACT_READY, EmailLanguage.EN,
                Map.of("contractNumber", "C-1"), subject(project), "<img src=x onerror=1>");

        assertThat(email.bodyHtml())
                .doesNotContain("<script", "<img")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;", "&quot;A&amp;B&quot;",
                        "Hello &lt;img src=x onerror=1&gt;,");
        assertThat(email.bodyText()).contains(project);
    }

    @Test
    void render_lineBreaksAndBidiInValues_neverReachTheSubject() {
        RenderedNotification inApp = new RenderedNotification("Title\r\nBcc: evil@example.com‮ x", "Body");

        RenderedEmail email = renderer.render(NotificationType.CONTRACT_READY, EmailLanguage.EN, Map.of(),
                subject("Shop"), "An", inApp);

        assertThat(email.subject()).isEqualTo("Title Bcc: evil@example.com x");
    }

    @Test
    void singleLine_nullAndTooLong() {
        assertThat(EmailLayout.singleLine(null, 10)).isEmpty();
        assertThat(EmailLayout.singleLine("a".repeat(600), 500)).hasSize(500);
    }

    @Test
    void render_vietnamese_usesBundleTextsAndDiacritics() {
        RenderedEmail email = render(NotificationType.PAYMENT_RECEIVED, EmailLanguage.VI, payment(),
                subject("Cửa hàng"), "Nguyễn An");

        assertThat(email.subject()).isEqualTo("Đã nhận thanh toán");
        assertThat(email.bodyText()).contains("Xin chào Nguyễn An,", "Dự án: Cửa hàng", "Xem hóa đơn: ",
                "Quản lý tùy chọn thông báo: ");
        assertThat(email.bodyHtml()).contains("<html lang=\"vi\">", "Nguyễn An");
    }

    @Test
    void render_english_usesBundleTexts() {
        RenderedEmail email = render(NotificationType.PAYMENT_RECEIVED, EmailLanguage.EN, payment(),
                subject("Shop"), "An");

        assertThat(email.subject()).isEqualTo("Payment received");
        assertThat(email.bodyText()).contains("Hello An,", "Project: Shop", "Project code: FIS-2026-0001",
                "View invoices: https://portal.example.com/app/payments",
                "Manage notification preferences: https://portal.example.com/app/settings?tab=notifications");
        assertThat(email.bodyHtml()).contains("<html lang=\"en\">",
                "href=\"https://portal.example.com/app/payments\"").doesNotContain("<img");
    }

    @Test
    void render_nullLanguageAndBlankName_defaultsToVietnameseGenericGreeting() {
        RenderedEmail email = render(NotificationType.PAYMENT_RECEIVED, null, payment(), subject("Shop"), "  ");

        assertThat(email.bodyText()).contains("Xin chào,\n").doesNotContain("Xin chào ,");
    }

    @Test
    void render_noSubjectAndNullParams_dropsDetailLinesAndRawKeys() {
        RenderedEmail email = renderer.render(NotificationType.CONTRACT_READY, EmailLanguage.EN, null, null, null,
                new RenderedNotification("Contract ready", "Please sign."));

        assertThat(email.bodyText()).contains("Please sign.", "https://portal.example.com/\n")
                .doesNotContain("Project:", "Project code:", "{", "email.detail", "email.button");
    }

    @Test
    void render_adminType_linksToAdminPages() {
        RenderedEmail email = render(NotificationType.ADMIN_PROJECT_CREATED, EmailLanguage.EN, Map.of(),
                subject("Shop"), "Admin");

        assertThat(email.bodyText()).contains("Open project: https://portal.example.com/admin/projects/" + projectId,
                "https://portal.example.com/admin/settings");
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void render_everyTypeBothLanguages_hasNoPlaceholderOrRawKey(NotificationType type) {
        for (EmailLanguage language : EmailLanguage.values()) {
            RenderedEmail email = render(type, language, Map.of(), subject("Shop"), "An");

            assertThat(email.subject()).isNotBlank();
            assertThat(email.bodyText()).doesNotContain("{", "}", "email.detail", "email.button",
                    "email." + type.name(), "notification.");
            assertThat(email.bodyHtml()).contains("</html>");
        }
    }

    private RenderedEmail render(NotificationType type, EmailLanguage language, Map<String, String> params,
                                 NotificationSubject subject, String name) {
        return renderer.render(type, language, params, subject, name,
                contentRenderer.render(type, language, params, subject));
    }

    private NotificationSubject subject(String projectName) {
        NotificationRecipient owner = new NotificationRecipient(UUID.randomUUID(), "An", UserStatus.ACTIVE);
        return new NotificationSubject(projectId, "FIS-2026-0001", projectName, BudgetCurrency.USD, owner);
    }

    private static Map<String, String> payment() {
        return Map.of("invoiceNumber", "INV-1", "amount", "2000.00", "currency", "USD");
    }

    private static PortalProperties properties() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl("https://portal.example.com/");
        return properties;
    }
}

package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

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
        RenderedNotification inApp = new RenderedNotification("Title\r\nBcc: evil@example.com\u202E x", "Body");

        RenderedEmail email = genericRenderer().render(NotificationType.CONTRACT_READY, EmailLanguage.EN, Map.of(),
                subject("Shop"), "An", inApp);

        assertThat(email.subject()).isEqualTo("Title Bcc: evil@example.com x");
    }

    @Test
    void render_lineBreaksInProjectName_neverReachTheTypeSubject() {
        RenderedEmail email = render(NotificationType.CONTRACT_READY, EmailLanguage.EN, Map.of(),
                subject("Shop\r\nBcc: evil@example.com"), "An");

        assertThat(email.subject()).isEqualTo("Contract ready to review: Shop Bcc: evil@example.com");
    }

    @Test
    void render_typeWithoutKeys_usesInAppTextsAndProjectDetails() {
        RenderedEmail email = genericRenderer().render(NotificationType.CONTRACT_READY, EmailLanguage.EN, Map.of(),
                subject("Shop"), "An", new RenderedNotification("Contract ready", "Please sign."));

        assertThat(email.subject()).isEqualTo("Contract ready");
        assertThat(email.bodyText()).contains("Contract ready", "Please sign.")
                .doesNotContain("{", "email.detail", "email.INVOICE");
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

        assertThat(email.subject()).contains("INV-1").doesNotContain("Payment");
        assertThat(email.bodyText()).contains("Xin chào Nguyễn An,", "Dự án: Cửa hàng", "Xem hóa đơn: ",
                "Quản lý tùy chọn thông báo: ");
        assertThat(email.bodyHtml()).contains("<html lang=\"vi\">", "Nguyễn An");
    }

    @Test
    void render_english_usesBundleTexts() {
        RenderedEmail email = render(NotificationType.PAYMENT_RECEIVED, EmailLanguage.EN, payment(),
                subject("Shop"), "An");

        assertThat(email.subject()).isEqualTo("Payment received for invoice INV-1");
        assertThat(email.bodyText()).contains("We have received your payment", "Hello An,", "Project: Shop",
                "Invoice number: INV-1", "Amount: ",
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

        assertThat(email.bodyText()).contains("Your contract is ready to review", "https://portal.example.com/\n")
                .doesNotContain("Project:", "Project code:", "Contract number:", "{", "email.detail",
                        "email.button");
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

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void everyType_hasItsOwnEmailTextsInBothLanguages(NotificationType type) {
        // in-app only types (Change Request, SD-epic-4 §8) have no email texts by design
        assumeTrue(type.emailEnabled());
        for (EmailLanguage language : EmailLanguage.values()) {
            assertThat(messages.text("email." + type.name() + ".subject", language, null)).isNotBlank();
            assertThat(messages.text("email." + type.name() + ".message", language, null)).isNotBlank();
            assertThat(messages.text("email." + type.name() + ".details", language, null)).isNotBlank();
        }
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void everyType_withAllParams_hasNoRawKeyOrPlaceholderInBothLanguages(NotificationType type) {
        for (EmailLanguage language : EmailLanguage.values()) {
            RenderedEmail email = render(type, language, allParams(), subject("Shop"), "An");

            assertThat(email.subject()).isNotBlank().doesNotContain("{", "}");
            assertThat(email.bodyText()).doesNotContain("{", "}", "email.detail", "email.button", "email." + type.name(), "notification.", "null");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "PRICE_ESTIMATED, /app/projects/",
            "CONTRACT_READY, /app/projects/",
            "CONTRACT_SIGNED, /app/projects/",
            "STAGE_ADVANCED, /app/projects/",
            "PROJECT_STATUS_CHANGED, /app/projects/",
            "INVOICE_CREATED, /app/payments",
            "PAYMENT_RECEIVED, /app/payments",
            "INVOICE_DUE_SOON, /app/payments",
            "INVOICE_OVERDUE, /app/payments",
            "ADMIN_PROJECT_CREATED, /admin/projects/",
            "ADMIN_PRICE_CONFIRMED, /admin/projects/",
            "ADMIN_RE_ESTIMATE_REQUESTED, /admin/projects/",
            "ADMIN_CUSTOMER_SIGNED, /admin/projects/",
            "ADMIN_PAYMENT_RECEIVED, /admin/payments",
            "ADMIN_PAYMENT_AFTER_CANCEL, /admin/payments"
    })
    void everyType_linksToItsPageWithTheAudienceFooter(NotificationType type, String path) {
        RenderedEmail email = render(type, EmailLanguage.EN, allParams(), subject("Shop"), "An");

        String link = "https://portal.example.com" + path + (path.endsWith("/") ? projectId : "");
        assertThat(email.bodyText()).contains(link)
                .contains(type.isAdminType() ? "Orivo admin portal" : "Orivo client portal");
    }

    @Test
    void customerEmails_formatMoneyAndDatesPerLanguageAndCurrency() {
        Map<String, String> vnd = Map.of("invoiceNumber", "INV-1", "invoiceKind", "DEPOSIT",
                "amount", "50000000.00", "currency", "VND", "dueDate", "2026-12-31");

        assertThat(render(NotificationType.INVOICE_CREATED, EmailLanguage.EN, vnd, subject("Shop"), "An").bodyText())
                .contains("50,000,000 VND", "31 Dec 2026", "Invoice type: deposit");
        assertThat(render(NotificationType.INVOICE_CREATED, EmailLanguage.VI, vnd, subject("Shop"), "An").bodyText())
                .contains("50.000.000 VND", "31/12/2026", "đặt cọc");
        assertThat(render(NotificationType.PAYMENT_RECEIVED, EmailLanguage.EN, payment(), subject("Shop"), "An")
                .bodyText()).contains("2,000.00 USD");
    }

    @Test
    void longProjectName_isCutInDetailAndSubject() {
        RenderedEmail email = render(NotificationType.CONTRACT_READY, EmailLanguage.EN, Map.of(),
                subject("x".repeat(1000)), "An");

        assertThat(email.subject().length()).isLessThanOrEqualTo(EmailOutbox.SUBJECT_MAX);
        assertThat(email.bodyText()).contains("Project: " + "x".repeat(254) + "…")
                .doesNotContain("Project: " + "x".repeat(256));
    }

    @Test
    void revisedPrice_usesRevisionTexts() {
        Map<String, String> params = Map.of("amount", "2500", "developmentDays", "30", "revision", "true");

        assertThat(render(NotificationType.PRICE_ESTIMATED, EmailLanguage.EN, params, subject("Shop"), "An")
                .subject()).isEqualTo("Price estimate updated: Shop");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ADMIN_CUSTOMER_SIGNED                | countersign the contract",
            "ADMIN_IDENTITY_VERIFICATION_REQUIRED | verify the customer's identity",
            "IDENTITY_VERIFIED                    | You can now sign the contract"
    })
    void signingFlowEmails_tellTheNextStepWithoutSensitiveData(NotificationType type, String instruction) {
        Map<String, String> params = Map.of("contractNumber", "C-1", "idNumber", "079123456789",
                "signatureImage", "data:image/png;base64,AAAA", "note", "SECRET-NOTE", "method", "VIDEO_CALL");

        RenderedEmail email = render(type, EmailLanguage.EN, params, subject("Shop"), "Admin");

        assertThat(email.bodyText()).contains(instruction, "Contract number: C-1")
                .doesNotContain("079123456789", "base64", "SECRET-NOTE", "VIDEO_CALL");
        assertThat(email.bodyHtml()).doesNotContain("079123456789", "base64", "SECRET-NOTE", "VIDEO_CALL");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "INVOICE_DUE_SOON | daysLeft    | 3 | Invoice INV-1 is due on 31 Dec 2026",
            "INVOICE_DUE_SOON | daysLeft    | 1 | Invoice INV-1 is due tomorrow",
            "INVOICE_DUE_SOON | daysLeft    | 0 | Invoice INV-1 is due today",
            "INVOICE_OVERDUE  | daysOverdue | 1 | Overdue: invoice INV-1 is 1 day past due",
            "INVOICE_OVERDUE  | daysOverdue | 7 | Overdue: invoice INV-1 is 7 days past due"
    })
    void reminderEmails_pickTheTextVariant(NotificationType type, String key, String days, String subject) {
        Map<String, String> params = Map.of("invoiceNumber", "INV-1", "amount", "2000", "currency", "USD",
                "dueDate", "2026-12-31", key, days);

        assertThat(render(type, EmailLanguage.EN, params, subject("Shop"), "An").subject()).isEqualTo(subject);
        assertThat(render(type, EmailLanguage.VI, params, subject("Shop"), "An").bodyText())
                .contains("INV-1").doesNotContain("{", "email.detail", "email.INVOICE");
    }

    @Test
    void reminderDueToday_dropsTheDaysLeftLine() {
        Map<String, String> params = Map.of("invoiceNumber", "INV-1", "daysLeft", "0");

        assertThat(render(NotificationType.INVOICE_DUE_SOON, EmailLanguage.EN, params, subject("Shop"), "An")
                .bodyText()).doesNotContain("Days left");
    }

    private EmailTemplateRenderer genericRenderer() {
        NotificationMessages noKeys = mock(NotificationMessages.class);
        lenient().when(noKeys.text(any(), any(), any())).thenAnswer(call -> call.getArgument(2));
        return new EmailTemplateRenderer(noKeys, contentRenderer, new PortalLinks(properties()));
    }

    private static Map<String, String> allParams() {
        return Map.ofEntries(Map.entry("amount", "2000.00"), Map.entry("currency", "USD"),
                Map.entry("developmentDays", "30"), Map.entry("contractNumber", "C-1"),
                Map.entry("stage", "HANDOVER"), Map.entry("status", "COMPLETED"),
                Map.entry("invoiceNumber", "INV-1"), Map.entry("invoiceKind", "DEPOSIT"),
                Map.entry("dueDate", "2026-12-31"), Map.entry("daysLeft", "3"), Map.entry("daysOverdue", "3"));
    }

    private RenderedEmail render(NotificationType type, EmailLanguage language, Map<String, String> params,
                                 NotificationSubject subject, String name) {
        return renderer.render(type, language, params, subject, name,
                contentRenderer.render(type, language, params, subject));
    }

    private NotificationSubject subject(String projectName) {
        NotificationRecipient owner = new NotificationRecipient(UUID.randomUUID(), "An", UserStatus.ACTIVE);
        return new NotificationSubject(projectId, "ORV-2026-0001", projectName, BudgetCurrency.USD, owner);
    }

    private static Map<String, String> payment() {
        return Map.of("invoiceNumber", "INV-1", "amount", "2000.00", "currency", "USD");
    }

    private static PortalProperties properties() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl("https://portal.example.com/");
        return properties;
    }

    @ParameterizedTest
    @CsvSource({
            "PAUSED, EN, Project paused: Shop, Project \"Shop\" has been paused., Reason:",
            "ACTIVE, EN, Project resumed: Shop, Project \"Shop\" has been resumed., Reason:",
            "PAUSED, VI, Dự án đã tạm dừng: Shop, Dự án \"Shop\" đã tạm dừng., Lý do:",
            "ACTIVE, VI, Dự án đã hoạt động trở lại: Shop, Dự án \"Shop\" đã hoạt động trở lại., Lý do:"
    })
    void render_pauseAndResume_showTheReasonEscapedInHtml(String status, EmailLanguage language,
            String expectedSubject, String sentence, String reasonLabel) {
        String reason = "<script>alert(1)</script> \"A&B\"\nsecond {projectName}";

        RenderedEmail email = renderer.render(NotificationType.PROJECT_STATUS_CHANGED, language,
                Map.of("status", status, "reason", reason), subject("Shop"), "An",
                new RenderedNotification("in-app title", "in-app body"));

        assertThat(email.subject()).isEqualTo(expectedSubject);
        assertThat(email.bodyText()).contains(sentence + "\n" + reasonLabel + " " + reason);
        assertThat(email.bodyHtml()).doesNotContain("<script")
                .contains("<br>" + reasonLabel,
                        "&lt;script&gt;alert(1)&lt;/script&gt; &quot;A&amp;B&quot;<br>second {projectName}");
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"POINT_RATE_PROPOSED", "ADMIN_POINT_RATE_CONFIRMED",
            "ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED"})
    void render_pointRateTypes_labelTheAmountAsARate(NotificationType type) {
        Map<String, String> params = Map.of("amount", "2.5", "currency", "USD", "revision", "false");

        RenderedEmail rate = render(type, EmailLanguage.EN, params, subject("Shop"), "An");
        RenderedEmail price = render(NotificationType.PRICE_ESTIMATED, EmailLanguage.EN, params, subject("Shop"),
                "An");

        String rateLabel = messages.text("email." + type.name() + ".detail.amount", EmailLanguage.EN, null);
        assertThat(rateLabel).isNotBlank();
        assertThat(rate.bodyText()).contains(rateLabel + ": ");
        assertThat(price.bodyText()).doesNotContain(rateLabel + ": ");
    }
}

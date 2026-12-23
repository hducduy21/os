package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.entity.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link NotificationContentRenderer} against the real vi/en bundles.
 *
 * @author Claude Code
 */
class NotificationContentRendererTest {

    private static final Map<String, String> ALL_PARAMS = Map.ofEntries(
            Map.entry("amount", "50000000.00"), Map.entry("currency", "VND"), Map.entry("developmentDays", "30"),
            Map.entry("contractNumber", "FP-2026-0001"), Map.entry("stage", "BUILD"),
            Map.entry("status", "COMPLETED"), Map.entry("invoiceNumber", "INV-1"),
            Map.entry("invoiceKind", "DEPOSIT"), Map.entry("dueDate", "2026-12-31"), Map.entry("daysLeft", "3"),
            Map.entry("daysOverdue", "2"), Map.entry("deposit", "10000000.00"), Map.entry("crCode", "CR-01"),
            Map.entry("changeRequestId", "id"));

    private final NotificationContentRenderer renderer =
            new NotificationContentRenderer(new NotificationMessages());
    private final NotificationSubject subject = new NotificationSubject(UUID.randomUUID(), "ORV-2026-0001", "Shop",
            BudgetCurrency.VND, new NotificationRecipient(UUID.randomUUID(), "An", UserStatus.ACTIVE));

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void everyType_hasOwnTextWithoutRawKeyOrPlaceholderInBothLanguages(NotificationType type) {
        for (EmailLanguage language : EmailLanguage.values()) {
            for (Map<String, String> params : new Map[]{ALL_PARAMS, Map.of()}) {
                for (NotificationSubject s : new NotificationSubject[]{subject, NotificationSubject.EMPTY}) {
                    RenderedNotification text = renderer.render(type, language, params, s);

                    assertThat(text.title()).isNotBlank().doesNotContain("{", "}", "notification.")
                            .isNotIn("Notification", "Thông báo");
                    assertThat(text.body()).isNotBlank().doesNotContain("{", "}", "notification.", "null");
                }
            }
        }
    }

    @Test
    void languages_formatMoneyDatesAndLabels() {
        RenderedNotification en = renderer.render(NotificationType.INVOICE_CREATED, EmailLanguage.EN, ALL_PARAMS,
                subject);
        RenderedNotification vi = renderer.render(NotificationType.INVOICE_CREATED, null, ALL_PARAMS, subject);

        assertThat(en.body()).contains("VND 50,000,000", "31 Dec 2026", "deposit", "INV-1", "Shop")
                .doesNotContain("$");
        assertThat(vi.title()).isEqualTo("Hóa đơn mới INV-1");
        assertThat(vi.body()).contains("50.000.000 VND", "31/12/2026", "đặt cọc");
    }

    @Test
    void revisedPrice_usesRevisionVariant() {
        Map<String, String> params = new HashMap<>(ALL_PARAMS);
        params.put("revision", "true");

        assertThat(renderer.render(NotificationType.PRICE_ESTIMATED, EmailLanguage.VI, params, subject).title())
                .isEqualTo("Báo giá đã được cập nhật");
        assertThat(renderer.render(NotificationType.PRICE_ESTIMATED, EmailLanguage.VI, ALL_PARAMS, subject).title())
                .isEqualTo("Đã có báo giá");
        // a type without a revised variant falls back to its base text
        assertThat(renderer.render(NotificationType.CONTRACT_READY, EmailLanguage.EN, params, subject).title())
                .isEqualTo("Contract ready");
    }

    @Test
    void signingProcessChanged_usesTheAppendixTextOnlyForAChangeRequest() {
        RenderedNotification contract = renderer.render(NotificationType.SIGNING_PROCESS_CHANGED, EmailLanguage.EN,
                Map.of("contractNumber", "FP-2026-0001"), subject);
        RenderedNotification appendix = renderer.render(NotificationType.SIGNING_PROCESS_CHANGED, EmailLanguage.EN,
                Map.of("crCode", "CR-01", "changeRequestId", "id"), subject);

        assertThat(contract.body()).contains("FP-2026-0001", "confirm the signer information");
        assertThat(appendix.title()).contains("CR-01");
        assertThat(appendix.body()).contains("CR-01", "nothing to do now").doesNotContain("signer information");
    }

    @Test
    void crPrice_formatsAmountAndDepositAndHasARevisedVariant() {
        Map<String, String> revised = new HashMap<>(ALL_PARAMS);
        revised.put("revision", "true");

        RenderedNotification first = renderer.render(NotificationType.CR_PRICE_ESTIMATED, EmailLanguage.EN,
                ALL_PARAMS, subject);
        RenderedNotification again = renderer.render(NotificationType.CR_PRICE_ESTIMATED, EmailLanguage.EN,
                revised, subject);

        assertThat(first.title()).isEqualTo("Change request CR-01 priced");
        assertThat(first.body()).contains("VND 50,000,000", "VND 10,000,000");
        assertThat(again.title()).isEqualTo("Change request CR-01 re-priced");
        assertThat(again.body()).contains("new price of VND 50,000,000");
    }

    @Test
    void userValues_areNotScannedOrCleaned_andLongTextIsCut() {
        String name = "A() {amount} $1 " + "x".repeat(1200);
        NotificationSubject odd = new NotificationSubject(UUID.randomUUID(), "C", name, BudgetCurrency.VND, null);

        RenderedNotification text = renderer.render(NotificationType.PAYMENT_RECEIVED, EmailLanguage.EN, ALL_PARAMS,
                odd);

        assertThat(text.body()).contains("A() {amount} $1").endsWith("…");
        assertThat(text.body().codePointCount(0, text.body().length())).isEqualTo(NotificationFormat.BODY_MAX);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "true, 0, NULL, revised.",
            "NULL, 0, NULL, today.",
            "NULL, ' 0 ', NULL, today.",
            "NULL, 1, NULL, one.",
            "NULL, NULL, 1, one.",
            "NULL, 2, NULL, ''",
            "NULL, NULL, 3, ''",
            "false, NULL, NULL, ''"
    })
    void variant_picksTheTextVariant(String revision, String daysLeft, String daysOverdue, String expected) {
        Map<String, String> params = new HashMap<>();
        params.put("revision", revision);
        params.put("daysLeft", daysLeft);
        params.put("daysOverdue", daysOverdue);

        assertThat(NotificationContentRenderer.variant(params)).isEqualTo(expected);
    }

    @Test
    void reminderVariants_changeTheInAppText() {
        Map<String, String> today = new HashMap<>(ALL_PARAMS);
        today.put("daysLeft", "0");
        today.remove("daysOverdue");
        Map<String, String> oneDayOverdue = new HashMap<>(ALL_PARAMS);
        oneDayOverdue.remove("daysLeft");
        oneDayOverdue.put("daysOverdue", "1");

        assertThat(renderer.render(NotificationType.INVOICE_DUE_SOON, EmailLanguage.EN, today, subject).title())
                .isEqualTo("Invoice due today");
        assertThat(renderer.render(NotificationType.INVOICE_OVERDUE, EmailLanguage.EN, oneDayOverdue, subject)
                .body()).contains("1 day overdue").doesNotContain("1 days");
    }

    @Test
    void label_unknownValueOrNull() {
        assertThat(renderer.label("stage", "NOPE", EmailLanguage.EN)).isEqualTo("NOPE");
        assertThat(renderer.label("stage", null, EmailLanguage.EN)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"WEBSITE,Web app,Web app", "MOBILE_APP,Mobile App,Mobile App",
            "BUSINESS_SITE,Website & Bán hàng,Website & Online store",
            "TOOLS,Hệ thống quản lý,Management system", "BOT,AI & Chatbot,AI & Chatbot",
            "SHEET_APP,Ứng dụng bảng tính,Spreadsheet app", "OTHER,Khác,Other"})
    void projectTypeLabels(ProjectType type, String vi, String en) {
        assertThat(renderer.label("projectType", type.name(), EmailLanguage.VI)).isEqualTo(vi);
        assertThat(renderer.label("projectType", type.name(), EmailLanguage.EN)).isEqualTo(en);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(EmailLanguage.class)
    void leadTypes_renderInBothLanguages(EmailLanguage language) {
        RenderedNotification created = renderer.render(NotificationType.ADMIN_LEAD_CREATED, language,
                Map.of("leadId", "id", "projectType", "MOBILE_APP"), NotificationSubject.EMPTY);
        RenderedNotification claimed = renderer.render(NotificationType.ADMIN_LEAD_CLAIMED, language,
                Map.of("leadId", "id"), subject);

        assertThat(created.body()).contains(language == EmailLanguage.EN ? "Mobile App" : "(")
                .doesNotContain("MOBILE_APP", "{", "notification.");
        assertThat(created.title() + claimed.title()).doesNotContain("notification.");
        assertThat(claimed.body()).contains(subject.projectName(), subject.projectCode()).doesNotContain("{");
    }

    @Test
    void variant_reasonParamPicksTheReasonText() {
        assertThat(NotificationContentRenderer.variant(Map.of("status", "PAUSED", "reason", "why")))
                .isEqualTo("reason.");
        assertThat(NotificationContentRenderer.variant(Map.of("status", "COMPLETED"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "PAUSED, EN, Project paused, paused, Reason:",
            "ACTIVE, EN, Project resumed, resumed, Reason:",
            "PAUSED, VI, Dự án đã tạm dừng, đã tạm dừng, Lý do:",
            "ACTIVE, VI, Dự án đã hoạt động trở lại, đã hoạt động trở lại, Lý do:"
    })
    void pauseAndResume_inAppTextCarriesTheReason(String status, EmailLanguage language, String title,
                                                  String verb, String reasonLabel) {
        RenderedNotification text = renderer.render(NotificationType.PROJECT_STATUS_CHANGED, language,
                Map.of("status", status, "reason", "Waiting for <assets>"), subject);

        assertThat(text.title()).isEqualTo(title);
        assertThat(text.body()).contains("Shop", verb, reasonLabel + " Waiting for <assets>");
    }

    @Test
    void transferReported_formatsThePaymentAmountInItsOwnCurrency() {
        Map<String, String> params = new HashMap<>(ALL_PARAMS);
        params.put("paymentAmount", "1923.08");
        params.put("paymentCurrency", "USD");

        RenderedNotification text = renderer.render(NotificationType.ADMIN_TRANSFER_REPORTED, EmailLanguage.EN,
                params, subject);

        assertThat(text.body()).contains("1,923.08", "USD", "INV-1", "An").doesNotContain("50,000,000");
    }

    @Test
    void transferNotReceived_showsTheReason() {
        Map<String, String> params = new HashMap<>(ALL_PARAMS);
        params.put("reason", "No money arrived");

        for (EmailLanguage language : EmailLanguage.values()) {
            assertThat(renderer.render(NotificationType.TRANSFER_NOT_RECEIVED, language, params, subject).body())
                    .contains("No money arrived", "INV-1");
        }
    }
}

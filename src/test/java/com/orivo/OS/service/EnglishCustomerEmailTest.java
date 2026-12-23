package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Unit tests of the English customer texts (US-129): bundle parity, enum labels and every customer email in
 * {@code en} without raw keys, placeholders or Vietnamese text.
 *
 * @author Claude Code
 */
class EnglishCustomerEmailTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");
    private static final Pattern RAW_KEY = Pattern.compile("\\b(email|notification)\\.[A-Za-z_]");
    /** Letters used by Vietnamese and not by English. */
    private static final Pattern VIETNAMESE = Pattern.compile(
            "[ăâđêôơưĂÂĐÊÔƠƯàáảãạèéẻẽẹìíỉĩịòóỏõọùúủũụỳýỷỹỵÀÁẢÃẠÈÉẺẼẸÌÍỈĨỊÒÓỎÕỌÙÚỦŨỤỲÝỶỸỴ\\u1EA0-\\u1EF9]");
    /** Placeholders holding the number that selects the singular variant. */
    private static final Set<String> COUNTS = Set.of("count", "daysLeft", "daysOverdue");
    /** One param set per text variant of {@link NotificationContentRenderer#variant(Map)}. */
    private static final List<Map<String, String>> VARIANTS = List.of(
            Map.of(),
            Map.of("revision", "true"),
            Map.of("daysLeft", "0"),
            Map.of("daysLeft", "1", "daysOverdue", "1"),
            Map.of("daysLeft", "3", "daysOverdue", "3"),
            Map.of("reason", "Waiting for content"),
            Map.of("changeRequestId", "cr-id", "crCode", "CR-01"));

    private final NotificationMessages messages = new NotificationMessages();
    private final NotificationContentRenderer contentRenderer = new NotificationContentRenderer(messages);
    private final EmailTemplateRenderer renderer =
            new EmailTemplateRenderer(messages, contentRenderer, portalLinks());

    @Test
    void bundles_haveTheSameKeys() throws IOException {
        assertThat(bundle("en").stringPropertyNames()).isNotEmpty()
                .containsExactlyInAnyOrderElementsOf(bundle("vi").stringPropertyNames());
    }

    @Test
    void bundles_haveTheSamePlaceholdersPerKey() throws IOException {
        Properties en = bundle("en");
        Properties vi = bundle("vi");

        for (String key : en.stringPropertyNames()) {
            Set<String> english = placeholders(en.getProperty(key));
            Set<String> vietnamese = placeholders(vi.getProperty(key, ""));
            // a singular variant may spell the count out ("1 day") where the other language keeps the placeholder
            if (key.contains(".one.")) {
                english.removeAll(COUNTS);
                vietnamese.removeAll(COUNTS);
            }
            assertThat(english).as(key).isEqualTo(vietnamese);
        }
    }

    @Test
    void englishBundle_hasNoBlankOrVietnameseValue() throws IOException {
        Properties en = bundle("en");

        for (String key : en.stringPropertyNames()) {
            assertThat(en.getProperty(key)).as(key).isNotBlank().doesNotContainPattern(VIETNAMESE);
        }
    }

    @Test
    void everyEnumValueUsedAsParam_hasALabelInBothLanguages() {
        Map<String, Enum<?>[]> groups = Map.of("stage", ProjectStage.values(), "status", ProjectStatus.values(),
                "invoiceKind", InvoiceKind.values(), "projectType", ProjectType.values());

        groups.forEach((group, values) -> {
            for (Enum<?> value : values) {
                for (EmailLanguage language : EmailLanguage.values()) {
                    assertThat(contentRenderer.label(group, value.name(), language))
                            .as("%s.%s (%s)", group, value.name(), language)
                            .isNotBlank().isNotEqualTo(value.name());
                }
            }
        });
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void everyEmailType_inEnglish_isCleanInEveryVariant(NotificationType type) {
        assumeTrue(type.emailEnabled());
        NotificationSubject subject = new NotificationSubject(UUID.randomUUID(), "ORV-2026-0001", "Shop",
                BudgetCurrency.USD, new NotificationRecipient(UUID.randomUUID(), "An", UserStatus.ACTIVE));

        for (Map<String, String> variant : VARIANTS) {
            Map<String, String> params = new HashMap<>(Map.of("amount", "2000.00", "currency", "USD",
                    "developmentDays", "30", "contractNumber", "C-1", "stage", "HANDOVER", "status", "PAUSED",
                    "invoiceNumber", "INV-1", "invoiceKind", "DEPOSIT", "dueDate", "2026-12-24",
                    "deposit", "500.00"));
            params.put("projectType", "TOOLS");
            params.putAll(variant);

            RenderedEmail email = renderer.render(type, EmailLanguage.EN, params, subject, "An",
                    contentRenderer.render(type, EmailLanguage.EN, params, subject));

            assertCleanEnglish(email);
        }
    }

    @ParameterizedTest
    @EnumSource(ChannelType.class)
    void chatDigest_inEnglish_isClean(ChannelType channel) {
        ChatUnreadEmailRenderer chat = new ChatUnreadEmailRenderer(messages, portalLinks());
        ChatUnreadEmailRenderer.Message message = new ChatUnreadEmailRenderer.Message(UUID.randomUUID(), null,
                false, LocalDateTime.of(2026, 12, 24, 3, 5), "Hello");

        RenderedEmail email = chat.render(new ChatUnreadEmailRenderer.Request(EmailLanguage.EN,
                NotificationAudience.OWNER, "An", UUID.randomUUID(), channel, "Shop", "ORV-2026-0001", 12,
                List.of(message)));

        assertCleanEnglish(email);
        assertThat(email.bodyText()).contains("24 Dec 2026, 10:05");
    }

    @Test
    void signCode_contractAndAppendix_inEnglish_areClean() {
        SignCodeEmailRenderer signCode = new SignCodeEmailRenderer(messages, portalLinks());

        for (UUID changeRequestId : new UUID[]{null, UUID.randomUUID()}) {
            RenderedEmail email = signCode.render(new IssuedSignCode(UUID.randomUUID(), "012345",
                    "owner@example.com", EmailLanguage.EN, UUID.randomUUID(), "Shop", changeRequestId,
                    changeRequestId == null ? null : "CR-07", LocalDateTime.of(2026, 1, 1, 0, 10),
                    LocalDateTime.of(2026, 1, 1, 0, 1)));

            assertCleanEnglish(email);
        }
    }

    @Test
    void leadInvite_inEnglish_isClean() {
        ProjectLead lead = LeadTestData.shared();
        lead.setTimeline(ProjectTimeline.URGENT);
        lead.setFeatures(List.of("Cart", "Pay"));

        RenderedEmail email = new LeadInviteEmailRenderer(messages).render(lead, EmailLanguage.EN);

        // the link placeholder is replaced at send time by LeadInviteEmailFinalizer
        String url = LeadInviteEmailFinalizer.URL_PLACEHOLDER;
        assertCleanEnglish(new RenderedEmail(email.subject(), email.bodyText().replace(url, ""),
                email.bodyHtml().replace(url, "")));
    }

    private static void assertCleanEnglish(RenderedEmail email) {
        assertThat(email.subject()).isNotBlank();
        for (String part : new String[]{email.subject(), email.bodyText(), email.bodyHtml()}) {
            assertThat(part).doesNotContainPattern(RAW_KEY).doesNotContainPattern(VIETNAMESE)
                    .doesNotContainPattern(PLACEHOLDER);
        }
        assertThat(email.subject() + email.bodyText()).doesNotContain("{", "}", "null");
    }

    private static Set<String> placeholders(String text) {
        Set<String> names = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static Properties bundle(String language) throws IOException {
        String path = "/" + NotificationMessages.BASENAME + "_" + language + ".properties";
        try (InputStream in = EnglishCustomerEmailTest.class.getResourceAsStream(path);
             Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            Properties properties = new Properties();
            properties.load(reader);
            return properties;
        }
    }

    private static PortalLinks portalLinks() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl("https://portal.example.com");
        return new PortalLinks(properties);
    }
}

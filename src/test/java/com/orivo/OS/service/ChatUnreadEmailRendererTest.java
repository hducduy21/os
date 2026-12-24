package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationAudience;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ChatUnreadEmailRenderer} against the real vi/en bundles (US-58-BE-2, SD-epic-5 §14.5, §14.8).
 *
 * @author Claude Code
 */
class ChatUnreadEmailRendererTest {

    private static final String BASE = "https://portal.example.com";
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 18, 3, 5);

    private final UUID channelId = UUID.randomUUID();
    private final ChatUnreadEmailRenderer renderer = new ChatUnreadEmailRenderer(new NotificationMessages(),
            portalLinks());

    @Test
    void render_projectChannel_english_subjectLabelSenderTimeAndLinks() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER, ChannelType.PROJECT,
                2, List.of(msg("Linh", false, T0, "Hello"), msg("Minh", false, T0.plusMinutes(1), "Hi"))));

        assertThat(email.subject()).isEqualTo("You have 2 new messages - Shop (ORV-2026-0001)");
        assertThat(email.bodyText()).contains("Linh", "Hello", "Minh", "Hi", "Shop (ORV-2026-0001)",
                "18 Dec 2026, 10:05", "18 Dec 2026, 10:06", BASE + "/app/messages?channel=" + channelId,
                BASE + "/app/settings?tab=notifications");
        assertThat(email.bodyHtml()).contains(BASE + "/app/messages?channel=" + channelId, "Hello", "18 Dec 2026, 10:05");
        assertThat(email.bodyText().indexOf("Linh")).isLessThan(email.bodyText().indexOf("Minh"));
    }

    @Test
    void render_vietnameseIsDefaultAndNullLanguageFallsBack() {
        RenderedEmail vi = renderer.render(request(EmailLanguage.VI, NotificationAudience.OWNER, ChannelType.PROJECT,
                1, List.of(msg("Linh", false, T0, "Xin chao"))));
        RenderedEmail none = renderer.render(request(null, NotificationAudience.OWNER, ChannelType.PROJECT,
                1, List.of(msg("Linh", false, T0, "Xin chao"))));
        RenderedEmail en = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER, ChannelType.PROJECT,
                1, List.of(msg("Linh", false, T0, "Xin chao"))));

        assertThat(vi.subject()).isNotEqualTo(en.subject());
        assertThat(none.subject()).isEqualTo(vi.subject());
        assertThat(vi.bodyText()).doesNotContain("email.CHAT_UNREAD_MESSAGES");
    }

    @Test
    void render_adminAudience_usesAdminLinks() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.ADMINS,
                ChannelType.PROJECT, 1, List.of(msg("Linh", false, T0, "Hello"))));

        assertThat(email.bodyText()).contains(BASE + "/admin/messages?channel=" + channelId,
                BASE + "/admin/settings");
        assertThat(email.bodyText()).doesNotContain("/app/messages");
    }

    @Test
    void render_supportChannel_usesSupportLabelInsteadOfProject() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.SUPPORT, 1, List.of(msg("Linh", false, T0, "Hello"))));

        assertThat(email.subject()).contains("Orivo support").doesNotContain("ORV-2026-0001");
    }

    @Test
    void render_moreThanTen_showsNewestTenOldestFirstAndMoreLine() {
        List<ChatUnreadEmailRenderer.Message> newest = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            newest.add(msg("S" + i, false, T0.plusMinutes(i), "text-" + String.format("%02d", i)));
        }

        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 25, newest));

        assertThat(email.subject()).contains("25 new messages");
        // newest 10 = indexes 2..11, the two oldest are cut; printed oldest first
        assertThat(email.bodyText()).doesNotContain("text-00", "text-01").contains("and 15 more");
        assertThat(email.bodyText().indexOf("text-02")).isLessThan(email.bodyText().indexOf("text-11"));
        assertThat(email.bodyText().split("text-\\d\\d", -1)).hasSize(11);
    }

    @Test
    void render_exactlyTen_hasNoMoreLine() {
        List<ChatUnreadEmailRenderer.Message> newest = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            newest.add(msg("S", false, T0.plusMinutes(i), "m" + i));
        }

        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 10, newest));

        assertThat(email.bodyText()).doesNotContain(" more");
    }

    @Test
    void cut_boundaryAtLimitKeepsTextAndOverLimitAddsEllipsis() {
        String atLimit = "a".repeat(ChatUnreadEmailRenderer.TEXT_MAX);

        assertThat(ChatUnreadEmailRenderer.cut(atLimit)).isEqualTo(atLimit);
        assertThat(ChatUnreadEmailRenderer.cut(atLimit + "b")).isEqualTo(atLimit + "…");
        assertThat(ChatUnreadEmailRenderer.cut(null)).isEmpty();
        assertThat(ChatUnreadEmailRenderer.cut("")).isEmpty();
    }

    @Test
    void cut_countsCodePointsAndNeverSplitsSurrogatePair() {
        String emoji = "\uD83D\uDE00";
        String text = emoji.repeat(ChatUnreadEmailRenderer.TEXT_MAX + 5);

        String cut = ChatUnreadEmailRenderer.cut(text);

        assertThat(cut).isEqualTo(emoji.repeat(ChatUnreadEmailRenderer.TEXT_MAX) + "…");
        assertThat(ChatUnreadEmailRenderer.cut(emoji.repeat(ChatUnreadEmailRenderer.TEXT_MAX)))
                .hasSize(2 * ChatUnreadEmailRenderer.TEXT_MAX);
    }

    @Test
    void render_longMessage_isCutInBothParts() {
        String longText = "x".repeat(1500);

        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 1, List.of(msg("Linh", false, T0, longText))));

        assertThat(email.bodyText()).contains("x".repeat(1000) + "…").doesNotContain("x".repeat(1001));
        assertThat(email.bodyHtml()).contains("x".repeat(1000) + "…").doesNotContain("x".repeat(1001));
    }

    @Test
    void render_htmlIsEscapedInHtmlPartAndNewlinesBecomeBr() {
        String hostile = "<script>alert(1)</script> & \"q\"\nsecond line";

        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 1, List.of(msg("<b>Mallory</b>", false, T0, hostile))));

        assertThat(email.bodyHtml()).doesNotContain("<script>", "<b>Mallory</b>")
                .contains("&lt;script&gt;", "&amp;", "&lt;b&gt;Mallory", "<br>");
    }

    @Test
    void render_hostileProjectNameAndRecipientName_areEscapedInHtml() {
        ChatUnreadEmailRenderer.Request request = new ChatUnreadEmailRenderer.Request(EmailLanguage.EN,
                NotificationAudience.OWNER, "<i>An</i>", channelId, ChannelType.PROJECT, "<img src=x>", "ORV-1", 1,
                List.of(msg("Linh", false, T0, "Hello")));

        RenderedEmail email = renderer.render(request);

        assertThat(email.bodyHtml()).doesNotContain("<img src=x>", "<i>An</i>");
    }

    @Test
    void render_blankSenderName_usesGenericLabelPerRole() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 2, List.of(msg(" ", true, T0, "from admin"),
                        msg(null, false, T0.plusMinutes(1), "from customer"))));

        assertThat(email.bodyText()).contains("Orivo", "Customer");
    }

    @Test
    void render_blankRecipientName_usesGenericGreeting_andNoLiteralNull() {
        ChatUnreadEmailRenderer.Request request = new ChatUnreadEmailRenderer.Request(EmailLanguage.EN,
                NotificationAudience.OWNER, " ", channelId, ChannelType.PROJECT, "Shop", null, 1,
                List.of(msg("Linh", false, T0, "Hello")));

        RenderedEmail email = renderer.render(request);

        assertThat(email.bodyText()).doesNotContain("null", "{name}");
        assertThat(email.subject()).isEqualTo("You have 1 new message - Shop");
    }

    @Test
    void render_totalSmallerThanShown_usesShownCount() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.PROJECT, 0, List.of(msg("Linh", false, T0, "Hello"))));

        assertThat(email.subject()).contains("1 new message -");
    }

    @Test
    void formatTime_convertsUtcToHoChiMinh() {
        assertThat(ChatUnreadEmailRenderer.formatTime(LocalDateTime.of(2026, 12, 31, 20, 30), EmailLanguage.VI))
                .isEqualTo("03:30 01/01/2027");
        assertThat(ChatUnreadEmailRenderer.formatTime(null, EmailLanguage.VI)).isEmpty();
    }

    @Test
    void formatTime_english_usesMonthNameInHoChiMinhTime() {
        // 20:30 UTC is 03:30 of the next day (and year) in Asia/Ho_Chi_Minh; no leading zero on the day
        assertThat(ChatUnreadEmailRenderer.formatTime(LocalDateTime.of(2026, 12, 31, 20, 30), EmailLanguage.EN))
                .isEqualTo("1 Jan 2027, 03:30");
        assertThat(ChatUnreadEmailRenderer.formatTime(null, EmailLanguage.EN)).isEmpty();
    }

    @Test
    void render_english_oneMessage_usesSingularWording() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER, ChannelType.PROJECT,
                1, List.of(msg("Linh", false, T0, "Hello"))));

        assertThat(email.subject()).isEqualTo("You have 1 new message - Shop (ORV-2026-0001)");
        assertThat(email.bodyText()).contains("New message - Shop (ORV-2026-0001)",
                "You have 1 unread message in the conversation Shop (ORV-2026-0001):");
        assertThat(email.bodyText()).doesNotContain("1 new messages", "1 unread messages", "email.CHAT_UNREAD_MESSAGES");
    }

    @Test
    void render_english_totalOneWithNoShownMessages_isSingular() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.SUPPORT, 1, List.of()));

        assertThat(email.subject()).isEqualTo("You have 1 new message - Orivo support");
    }

    @Test
    void render_english_twoMessages_keepsPluralWording() {
        RenderedEmail email = renderer.render(request(EmailLanguage.EN, NotificationAudience.OWNER,
                ChannelType.SUPPORT, 2, List.of(msg("Linh", false, T0, "a"), msg("Linh", false, T0, "b"))));

        assertThat(email.subject()).isEqualTo("You have 2 new messages - Orivo support");
        assertThat(email.bodyText()).contains("New messages - Orivo support", "You have 2 unread messages");
    }

    @Test
    void render_vietnamese_oneMessage_fallsBackToBaseKeys() {
        RenderedEmail email = renderer.render(request(EmailLanguage.VI, NotificationAudience.OWNER,
                ChannelType.PROJECT, 1, List.of(msg("Linh", false, T0, "Xin chao"))));

        assertThat(email.subject()).isEqualTo("Bạn có 1 tin nhắn mới - Shop (ORV-2026-0001)");
        assertThat(email.bodyText()).contains("Bạn có 1 tin nhắn chưa đọc trong cuộc trò chuyện Shop (ORV-2026-0001):")
                .doesNotContain("email.CHAT_UNREAD_MESSAGES");
    }

    @Test
    void render_multilineSubjectInputs_stayOneLine() {
        ChatUnreadEmailRenderer.Request request = new ChatUnreadEmailRenderer.Request(EmailLanguage.EN,
                NotificationAudience.OWNER, "An", channelId, ChannelType.PROJECT, "Line1\r\nBcc: x@evil.com", "C", 1,
                List.of(msg("Linh", false, T0, "Hello")));

        assertThat(renderer.render(request).subject()).doesNotContain("\n", "\r");
    }

    private ChatUnreadEmailRenderer.Request request(EmailLanguage language, NotificationAudience audience,
                                                    ChannelType type, long total,
                                                    List<ChatUnreadEmailRenderer.Message> messages) {
        boolean project = type == ChannelType.PROJECT;
        return new ChatUnreadEmailRenderer.Request(language, audience, "An", channelId, type,
                project ? "Shop" : null, project ? "ORV-2026-0001" : null, total, messages);
    }

    private static ChatUnreadEmailRenderer.Message msg(String sender, boolean admin, LocalDateTime at, String text) {
        return new ChatUnreadEmailRenderer.Message(UUID.randomUUID(), sender, admin, at, text);
    }

    private static PortalLinks portalLinks() {
        PortalProperties properties = new PortalProperties();
        properties.setBaseUrl(BASE);
        return new PortalLinks(properties);
    }
}

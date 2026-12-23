package com.orivo.OS.service;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationAudience;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Renders the batched email of unread chat messages (US-58-BE-2, SD-epic-5 §14.5) in the recipient's language from
 * the {@code i18n/notifications} bundles (keys {@code email.CHAT_UNREAD_MESSAGES.*}), using {@link EmailLayout}
 * (which escapes every value). The newest {@link #MAX_SHOWN} messages are shown oldest first, each with sender,
 * time ({@code HH:mm dd/MM/yyyy}, in English {@code d MMM yyyy, HH:mm}; Asia/Ho_Chi_Minh) and text cut at {@link #TEXT_MAX} code points + an ellipsis;
 * "and N more" when there are more. Pure rendering: no repository access.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatUnreadEmailRenderer {

    /** {@code email_outbox.notification_type} of chat emails (no {@code NotificationType} value, no in-app row). */
    public static final String NOTIFICATION_TYPE = "CHAT_UNREAD_MESSAGES";
    /** Number of messages printed in one email. */
    public static final int MAX_SHOWN = 10;
    /** Longest message text (code points) before it is cut with an ellipsis. */
    public static final int TEXT_MAX = 1000;

    static final String PREFIX = "email." + NOTIFICATION_TYPE + ".";
    static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    static final DateTimeFormatter TIME_FORMAT_EN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final String ELLIPSIS = "…";
    /** Bundle variant for exactly one pending message (singular wording, BUG-094). */
    static final String ONE_VARIANT = "one.";

    private final NotificationMessages messages;
    private final PortalLinks portalLinks;

    /**
     * One pending message.
     *
     * @param id          the message id
     * @param senderName  the sender's full name; blank gives the generic sender label
     * @param senderAdmin whether the sender is an admin (generic label "Orivo")
     * @param createdAt   creation time (UTC wall time)
     * @param content     the message text
     * @author Claude Code
     */
    public record Message(UUID id, String senderName, boolean senderAdmin, LocalDateTime createdAt, String content) {
    }

    /**
     * Everything one email needs.
     *
     * @param language       the recipient's email language; null = default
     * @param audience       {@link NotificationAudience#ADMINS} for admin recipients, else OWNER (customer)
     * @param recipientName  the recipient's name; blank gives the generic greeting
     * @param channelId      the chat channel id (conversation link)
     * @param channelType    the channel type
     * @param projectName    project name of a PROJECT channel, else null
     * @param projectCode    project code of a PROJECT channel, else null
     * @param totalCount     number of pending messages in this window
     * @param newestMessages the newest pending messages (at most {@link #MAX_SHOWN} are printed), any order
     * @author Claude Code
     */
    public record Request(EmailLanguage language, NotificationAudience audience, String recipientName,
                          UUID channelId, ChannelType channelType, String projectName, String projectCode,
                          long totalCount, List<Message> newestMessages) {
    }

    /**
     * Renders the email.
     *
     * @param request the email data
     * @return subject, text and HTML parts
     * @author Claude Code
     */
    public RenderedEmail render(Request request) {
        log.info("render - start: channel={}", request.channelId());
        EmailLanguage lang = request.language() == null ? EmailLanguage.DEFAULT : request.language();
        NotificationAudience audience = request.audience() == null ? NotificationAudience.OWNER : request.audience();
        List<Message> shown = shownOldestFirst(request.newestMessages());
        long total = Math.max(request.totalCount(), shown.size());
        Map<String, String> values = Map.of(
                "count", Long.toString(total),
                "channel", channelLabel(request, lang));

        // singular wording for exactly one message (BUG-094): "one.<part>" first, base key as fallback
        String variant = total == 1 ? ONE_VARIANT : "";
        String headline = text(variant, "headline", lang, values);
        String subject = EmailLayout.singleLine(text(variant, "subject", lang, values), EmailOutbox.SUBJECT_MAX);
        List<EmailLayout.MessageItem> items = new ArrayList<>(shown.size());
        for (Message message : shown) {
            items.add(new EmailLayout.MessageItem(senderLabel(message, lang), formatTime(message.createdAt(), lang),
                    cut(message.content())));
        }
        long more = total - shown.size();
        String moreLine = more > 0 ? text("more", lang, Map.of("count", Long.toString(more))) : null;

        EmailLayout.Content content = new EmailLayout.Content(
                lang.code(),
                headline,
                greeting(request.recipientName(), lang),
                text(variant, "message", lang, values),
                List.of(),
                text("button", lang, values),
                portalLinks.chat(audience, request.channelId()),
                messages.text("email.linkHint", lang, ""),
                messages.text("email.footer." + audience.name(), lang, messages.text("email.footer", lang, "")),
                messages.text("email.preferences", lang, ""),
                portalLinks.preferences(audience),
                messages.text("email.brand", lang, "Orivo"));
        RenderedEmail email = new RenderedEmail(subject, EmailLayout.text(content, items, moreLine),
                EmailLayout.html(content, items, moreLine));
        log.info("render - end: channel={} shown={} total={}", request.channelId(), items.size(), total);
        return email;
    }

    /**
     * Cuts a message text to {@link #TEXT_MAX} code points followed by an ellipsis (surrogate-safe).
     *
     * @param text the text; null gives an empty string
     * @return the text, possibly cut
     * @author Claude Code
     */
    static String cut(String text) {
        if (text == null) {
            return "";
        }
        if (text.codePointCount(0, text.length()) <= TEXT_MAX) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, TEXT_MAX)) + ELLIPSIS;
    }

    /**
     * Formats a stored UTC wall time in Asia/Ho_Chi_Minh: {@code HH:mm dd/MM/yyyy} (vi) or
     * {@code d MMM yyyy, HH:mm} (en, US-129: the month name keeps the date unambiguous).
     *
     * @param createdAt the stored time; null gives an empty string
     * @param language  the language
     * @return the formatted time
     * @author Claude Code
     */
    static String formatTime(LocalDateTime createdAt, EmailLanguage language) {
        if (createdAt == null) {
            return "";
        }
        return AppTime.toInstant(createdAt).atZone(AppTime.BUSINESS_ZONE)
                .format(language == EmailLanguage.EN ? TIME_FORMAT_EN : TIME_FORMAT);
    }

    private static List<Message> shownOldestFirst(List<Message> newest) {
        if (newest == null || newest.isEmpty()) {
            return List.of();
        }
        Comparator<Message> byTime = Comparator.comparing(Message::createdAt,
                Comparator.nullsFirst(Comparator.naturalOrder()));
        List<Message> sorted = new ArrayList<>(newest);
        sorted.sort(byTime.reversed());
        List<Message> shown = new ArrayList<>(sorted.subList(0, Math.min(MAX_SHOWN, sorted.size())));
        shown.sort(byTime);
        return shown;
    }

    private String channelLabel(Request request, EmailLanguage lang) {
        if (request.channelType() == ChannelType.PROJECT && request.projectName() != null
                && !request.projectName().isBlank()) {
            String name = NotificationFormat.truncate(request.projectName().strip(), NotificationFormat.NAME_MAX);
            String code = request.projectCode();
            return code == null || code.isBlank() ? name : name + " (" + code.strip() + ")";
        }
        return messages.text(PREFIX + "channel.support", lang, "Orivo");
    }

    private String senderLabel(Message message, EmailLanguage lang) {
        if (message.senderName() != null && !message.senderName().isBlank()) {
            return NotificationFormat.truncate(message.senderName().strip(), NotificationFormat.NAME_MAX);
        }
        return messages.text(PREFIX + (message.senderAdmin() ? "sender.admin" : "sender.customer"), lang, "Orivo");
    }

    private String greeting(String recipientName, EmailLanguage lang) {
        if (recipientName == null || recipientName.isBlank()) {
            return messages.text("email.greeting.generic", lang, "");
        }
        String name = NotificationFormat.truncate(recipientName.strip(), NotificationFormat.NAME_MAX);
        return NotificationContentRenderer.fill(messages.text("email.greeting", lang, "{name}"), Map.of("name", name));
    }

    private String text(String part, EmailLanguage lang, Map<String, String> values) {
        return NotificationContentRenderer.fill(messages.text(PREFIX + part, lang, ""), values);
    }

    /**
     * Text of a part with an optional variant ({@code one.}): the variant key when the bundle has it, else the base key.
     */
    private String text(String variant, String part, EmailLanguage lang, Map<String, String> values) {
        String template = variant.isEmpty() ? null : messages.text(PREFIX + variant + part, lang, null);
        if (template == null) {
            template = messages.text(PREFIX + part, lang, "");
        }
        return NotificationContentRenderer.fill(template, values);
    }
}

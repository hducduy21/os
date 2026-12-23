package com.orivo.OS.service;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renders the base notification email (US-51-BE-2, SD-epic-5 §7) from the {@code i18n/notifications} bundles in the
 * recipient's language: subject, headline, greeting by name (generic fallback), message, detail lines, one button
 * plus the plain link, footer ({@code email.footer.<AUDIENCE>}, else {@code email.footer}) with the "Manage
 * notification preferences" link. Layout and escaping live in
 * {@link EmailLayout}.
 * <p>
 * Keys per type (all optional; US-52/US-53 add them): {@code email.<TYPE>.subject|headline|message|button}
 * (variant {@code email.<TYPE>.<variant>.*}, see {@link NotificationContentRenderer#variant(Map)}, also for
 * {@code details}) and {@code email.<TYPE>.details}, a comma
 * list of detail names labelled by {@code email.<TYPE>.detail.<name>}, else {@code email.detail.<name>}. A type without keys uses the generic layout: the
 * in-app title as subject/headline, the in-app body as message, project name and code as details. Missing values
 * drop their line; no raw key or {@code {...}} is ever sent.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailTemplateRenderer {

    static final String PREFIX = "email.";
    static final String GENERIC_DETAILS = "projectName,projectCode";
    /** Longest detail value (code points) before it is cut with an ellipsis. */
    static final int DETAIL_MAX = 255;

    private final NotificationMessages messages;
    private final NotificationContentRenderer contentRenderer;
    private final PortalLinks portalLinks;

    /**
     * Renders the email of one notification for one recipient.
     *
     * @param type          the notification type
     * @param language      the recipient's language; null counts as {@link EmailLanguage#DEFAULT}
     * @param params        the event params; may be null
     * @param subject       the project snapshot; may be null
     * @param recipientName the recipient's display name; blank gives the generic greeting
     * @param inApp         the in-app text rendered in the same language (fallback of the generic layout)
     * @return the rendered email
     * @author Claude Code
     */
    public RenderedEmail render(NotificationType type, EmailLanguage language, Map<String, String> params,
                                NotificationSubject subject, String recipientName, RenderedNotification inApp) {
        log.info("render - start: type={}", type);
        EmailLanguage lang = language == null ? EmailLanguage.DEFAULT : language;
        Map<String, String> safeParams = params == null ? Map.of() : params;
        NotificationSubject safeSubject = subject == null ? NotificationSubject.EMPTY : subject;
        Map<String, String> values = contentRenderer.values(lang, safeParams, safeSubject);
        String variant = NotificationContentRenderer.variant(safeParams);

        String headline = orElse(typeText(type, variant, "headline", lang, values), inApp.title());
        String emailSubject = EmailLayout.singleLine(orElse(typeText(type, variant, "subject", lang, values),
                headline), EmailOutbox.SUBJECT_MAX);
        String message = orElse(typeText(type, variant, "message", lang, values), inApp.body());
        String button = orElse(typeText(type, "", "button", lang, values),
                messages.text(PREFIX + "button." + type.linkTarget().name(), lang,
                        messages.text(PREFIX + "button.default", lang, "")));

        EmailLayout.Content content = new EmailLayout.Content(
                lang.code(),
                headline,
                greeting(recipientName, lang),
                message,
                details(type, variant, lang, values, safeSubject),
                button,
                portalLinks.forTarget(type.linkTarget(), safeSubject.projectId()),
                messages.text(PREFIX + "linkHint", lang, ""),
                messages.text(PREFIX + "footer." + type.audience().name(), lang,
                        messages.text(PREFIX + "footer", lang, "")),
                messages.text(PREFIX + "preferences", lang, ""),
                portalLinks.preferences(type.audience()),
                messages.text(PREFIX + "brand", lang, "Orivo"));
        RenderedEmail email = new RenderedEmail(emailSubject, EmailLayout.text(content), EmailLayout.html(content));
        log.info("render - end: type={}", type);
        return email;
    }

    private String typeText(NotificationType type, String variant, String part, EmailLanguage lang,
                            Map<String, String> values) {
        String text = variant.isEmpty() ? null
                : messages.text(PREFIX + type.name() + "." + variant + part, lang, null);
        if (text == null) {
            text = messages.text(PREFIX + type.name() + "." + part, lang, null);
        }
        return text == null ? null : NotificationContentRenderer.fill(text, values);
    }

    private String greeting(String recipientName, EmailLanguage lang) {
        if (recipientName == null || recipientName.isBlank()) {
            return messages.text(PREFIX + "greeting.generic", lang, "");
        }
        String name = NotificationFormat.truncate(recipientName.strip(), DETAIL_MAX);
        return NotificationContentRenderer.fill(messages.text(PREFIX + "greeting", lang, "{name}"),
                Map.of("name", name));
    }

    private List<EmailLayout.Detail> details(NotificationType type, String variant, EmailLanguage lang,
                                             Map<String, String> values, NotificationSubject subject) {
        String names = messages.text(PREFIX + type.name() + ".details", lang, GENERIC_DETAILS);
        if (!variant.isEmpty()) {
            names = messages.text(PREFIX + type.name() + "." + variant + "details", lang, names);
        }
        List<EmailLayout.Detail> details = new ArrayList<>();
        for (String raw : names.split(",")) {
            String name = raw.trim();
            if (name.isEmpty()) {
                continue;
            }
            // a type may name a value more precisely, e.g. the amount of a rate per story point (US-137)
            String label = messages.text(PREFIX + type.name() + ".detail." + name, lang,
                    messages.text(PREFIX + "detail." + name, lang, null));
            String value = detailValue(name, values, subject);
            if (label != null && value != null && !value.isBlank()) {
                details.add(new EmailLayout.Detail(label, NotificationFormat.truncate(value.strip(), DETAIL_MAX)));
            }
        }
        return details;
    }

    private static String detailValue(String name, Map<String, String> values, NotificationSubject subject) {
        // subject values without the text fallbacks ("your project", "A customer", "-"): a missing value drops the line
        return switch (name) {
            case "projectName" -> subject.projectName();
            case "projectCode" -> subject.projectCode();
            case "customerName" -> subject.customerName();
            default -> values.get(name);
        };
    }

    private static String orElse(String value, String fallback) {
        return value == null || value.isBlank() ? (fallback == null ? "" : fallback) : value;
    }
}

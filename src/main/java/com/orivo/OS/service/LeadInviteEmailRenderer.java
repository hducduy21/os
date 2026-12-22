package com.orivo.OS.service;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.EmailLanguage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Renders the email that presents a prepared project to its future customer (US-104, SD-epic-10 §4.4) from the
 * {@code i18n/notifications} bundles (keys {@code email.PROJECT_LEAD_INVITE.*}), using {@link EmailLayout} (which
 * escapes every value). The link is only the placeholder of {@link LeadInviteEmailFinalizer}. Internal notes and
 * contact data other than the greeting name are never printed. Pure rendering: no repository access.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LeadInviteEmailRenderer {

    /** {@code email_outbox.notification_type} of these emails (no {@code NotificationType} value, no in-app row). */
    public static final String NOTIFICATION_TYPE = "PROJECT_LEAD_INVITE";
    /** Longest description (code points, ellipsis included). */
    public static final int DESCRIPTION_MAX = 1000;
    /** Number of features listed before "and N more". */
    public static final int FEATURES_MAX = 20;

    private static final String PREFIX = "email." + NOTIFICATION_TYPE + ".";

    private final NotificationMessages messages;

    /**
     * Renders the email of a lead that has all required fields and a link expiry.
     *
     * @param lead     the lead
     * @param language the email language; null = default
     * @return subject, text and HTML parts holding the link placeholder
     */
    public RenderedEmail render(ProjectLead lead, EmailLanguage language) {
        log.info("render - start: lead={}", lead.getId());
        EmailLanguage lang = language == null ? EmailLanguage.DEFAULT : language;
        String name = EmailLayout.singleLine(lead.getName(), NotificationFormat.NAME_MAX);
        Map<String, String> values = Map.of("projectName", name);
        EmailLayout.Content content = new EmailLayout.Content(
                lang.code(),
                text("headline", lang, values),
                greeting(lead.getContactName(), lang),
                text("message", lang, values),
                details(lead, name, lang),
                text("button", lang, values),
                LeadInviteEmailFinalizer.URL_PLACEHOLDER,
                messages.text("email.linkHint", lang, ""),
                text("footer", lang, values),
                null,
                null,
                messages.text("email.brand", lang, "Orivo"));
        RenderedEmail email = new RenderedEmail(
                EmailLayout.singleLine(text("subject", lang, values), EmailOutbox.SUBJECT_MAX),
                EmailLayout.text(content), EmailLayout.html(content));
        log.info("render - end: lead={}", lead.getId());
        return email;
    }

    private List<EmailLayout.Detail> details(ProjectLead lead, String name, EmailLanguage lang) {
        List<EmailLayout.Detail> details = new ArrayList<>();
        details.add(detail("projectName", name, lang));
        details.add(detail("type", messages.text("notification.label.projectType." + lead.getType().name(), lang,
                lead.getType().name()), lang));
        if (lead.getTimeline() != null) {
            details.add(detail("timeline", messages.text(PREFIX + "timeline." + lead.getTimeline().name(), lang,
                    lead.getTimeline().name()), lang));
        }
        details.add(detail("description",
                NotificationFormat.truncate(lead.getDescription().strip(), DESCRIPTION_MAX), lang));
        String features = features(lead, lang);
        if (!features.isEmpty()) {
            details.add(detail("features", features, lang));
        }
        String expiry = AppTime.toInstant(lead.getLinkExpiresAt()).atZone(AppTime.BUSINESS_ZONE).toLocalDate()
                .toString();
        details.add(detail("expiresAt", NotificationFormat.date(expiry, lang), lang));
        return details;
    }

    /** One "- name" line per feature; the names of the detailed specs are used when there is no simple list. */
    private String features(ProjectLead lead, EmailLanguage lang) {
        List<String> names = lead.getFeatures().isEmpty()
                ? lead.getFeatureSpecs().stream().map(FeatureSpec::getName).toList()
                : lead.getFeatures();
        String lines = names.stream().limit(FEATURES_MAX)
                .map(feature -> "- " + EmailLayout.singleLine(feature, NotificationFormat.NAME_MAX))
                .collect(Collectors.joining("\n"));
        int more = names.size() - FEATURES_MAX;
        return more > 0 ? lines + "\n" + text("more", lang, Map.of("count", Integer.toString(more))) : lines;
    }

    private EmailLayout.Detail detail(String key, String value, EmailLanguage lang) {
        return new EmailLayout.Detail(messages.text(PREFIX + "label." + key, lang, key), value);
    }

    private String greeting(String contactName, EmailLanguage lang) {
        String name = EmailLayout.singleLine(contactName, NotificationFormat.NAME_MAX);
        if (name.isEmpty()) {
            return messages.text("email.greeting.generic", lang, "");
        }
        return NotificationContentRenderer.fill(messages.text("email.greeting", lang, "{name}"), Map.of("name", name));
    }

    private String text(String part, EmailLanguage lang, Map<String, String> values) {
        return NotificationContentRenderer.fill(messages.text(PREFIX + part, lang, ""), values);
    }
}

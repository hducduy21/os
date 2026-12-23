package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders the stored in-app title/body of a notification in the recipient's language (SD-epic-5 §7) from the
 * bundle keys {@code notification.<TYPE>.title|body} (variant {@code notification.<TYPE>.<variant>.*}, see
 * {@link #variant(Map)}). Named placeholders ({@code {projectName}}, {@code {projectCode}},
 * {@code {customerName}} and every param key) are replaced by formatted values: {@code amount} in the project
 * currency (also {@code deposit}, epic-4), {@code paymentAmount} in {@code paymentCurrency} (US-132), {@code dueDate} as a business date, {@code stage}/{@code status}/{@code invoiceKind}/{@code projectType} as labels. A
 * missing value never leaves a raw key or {@code {...}} in the text. Title/body are cut to 255/1000 code points.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationContentRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");
    private static final String PREFIX = "notification.";
    private static final String LABEL_PREFIX = "notification.label.";

    private final NotificationMessages messages;

    /**
     * Renders title and body of a notification.
     *
     * @param type     the notification type
     * @param language the recipient's language; null counts as {@link EmailLanguage#DEFAULT}
     * @param params   the event params (plain strings); may be null
     * @param subject  the project snapshot; may be null
     * @return the rendered text, never null fields
     */
    public RenderedNotification render(NotificationType type, EmailLanguage language, Map<String, String> params,
                                       NotificationSubject subject) {
        log.info("render - start: type={}", type);
        EmailLanguage lang = language == null ? EmailLanguage.DEFAULT : language;
        Map<String, String> safeParams = params == null ? Map.of() : params;
        NotificationSubject safeSubject = subject == null ? NotificationSubject.EMPTY : subject;
        Map<String, String> values = values(lang, safeParams, safeSubject);
        String variant = variant(safeParams);
        String title = fill(template(type, variant, "title", lang), values);
        String body = fill(template(type, variant, "body", lang), values);
        RenderedNotification rendered = new RenderedNotification(
                NotificationFormat.truncate(title, NotificationFormat.TITLE_MAX),
                NotificationFormat.truncate(body, NotificationFormat.BODY_MAX));
        log.info("render - end: type={}", type);
        return rendered;
    }

    /**
     * Returns the text variant of a notification, tried before the base key ({@code <TYPE>.<variant><part>}):
     * {@code revised.} when {@code revision=true} (C1), {@code today.} when {@code daysLeft=0} and {@code one.} when
     * {@code daysLeft=1} or {@code daysOverdue=1} (C7, singular wording); {@code reason.} when the event carries a {@code reason}
     * (project status change); {@code appendix.} when it concerns a Change Request ({@code changeRequestId}, used by
     * {@code SIGNING_PROCESS_CHANGED}); otherwise none. A type without texts for the variant uses its base texts.
     *
     * @param params the event params; never null
     * @return the variant prefix ending with a dot, or an empty string
     * @author Claude Code
     */
    public static String variant(Map<String, String> params) {
        if ("true".equalsIgnoreCase(params.get("revision"))) {
            return "revised.";
        }
        if ("0".equals(trimmed(params.get("daysLeft")))) {
            return "today.";
        }
        if ("1".equals(trimmed(params.get("daysLeft"))) || "1".equals(trimmed(params.get("daysOverdue")))) {
            return "one.";
        }
        if (trimmed(params.get("reason")) != null) {
            return "reason.";
        }
        if (trimmed(params.get("changeRequestId")) != null) {
            return "appendix.";
        }
        return "";
    }

    private static String trimmed(String value) {
        return value == null ? null : value.trim();
    }

    /**
     * Returns the label of an enum-valued param ({@code stage}, {@code status}, {@code invoiceKind}).
     *
     * @param group    the label group (the param key)
     * @param value    the enum name
     * @param language the language
     * @return the label, or the raw value when the bundle has none
     */
    public String label(String group, String value, EmailLanguage language) {
        if (value == null) {
            return "";
        }
        return messages.text(LABEL_PREFIX + group + "." + value, language, value);
    }

    private String template(NotificationType type, String variant, String part, EmailLanguage lang) {
        String base = PREFIX + type.name() + "." + part;
        String text = variant.isEmpty() ? null
                : messages.text(PREFIX + type.name() + "." + variant + part, lang, null);
        if (text == null) {
            text = messages.text(base, lang, null);
        }
        if (text == null) {
            // never store a raw key: fall back to the generic text of the language
            log.warn("template - missing bundle key {} ({})", base, lang.code());
            text = messages.text(PREFIX + "generic." + part, lang, "");
        }
        return text;
    }

    /**
     * Returns the formatted placeholder values of a notification (also used by {@link EmailTemplateRenderer}).
     *
     * @param lang    the language
     * @param params  the event params
     * @param subject the project snapshot
     * @return placeholder name -> formatted value (never null values)
     */
    Map<String, String> values(EmailLanguage lang, Map<String, String> params, NotificationSubject subject) {
        Map<String, String> values = new HashMap<>();
        params.forEach((key, value) -> values.put(key, value == null ? "" : value));
        values.put("amount", NotificationFormat.money(params.get("amount"), params.get("currency"),
                subject.currency(), lang));
        values.put("deposit", NotificationFormat.money(params.get("deposit"), params.get("currency"),
                subject.currency(), lang));
        values.put("paymentAmount", NotificationFormat.money(params.get("paymentAmount"),
                params.get("paymentCurrency"), subject.currency(), lang));
        values.put("dueDate", NotificationFormat.date(params.get("dueDate"), lang));
        for (String group : new String[]{"stage", "status", "invoiceKind", "projectType"}) {
            values.put(group, label(group, params.get(group), lang));
        }
        String fallbackProject = messages.text(LABEL_PREFIX + "project", lang, "");
        values.put("projectName", firstNonBlank(subject.projectName(), subject.projectCode(), fallbackProject));
        values.put("projectCode", firstNonBlank(subject.projectCode(), "-"));
        values.put("customerName", firstNonBlank(subject.customerName(),
                messages.text(LABEL_PREFIX + "customer", lang, "")));
        return values;
    }

    /**
     * Fills named placeholders; placeholders without a value are dropped with the gaps they leave.
     *
     * @param template the bundle text
     * @param values   placeholder name -> value
     * @return the filled text
     */
    static String fill(String template, Map<String, String> values) {
        // 1) drop placeholders without a value from the template and close the gaps they leave (the cleanup never
        //    touches user values such as a project name containing "()")
        Matcher empties = PLACEHOLDER.matcher(template);
        StringBuilder skeleton = new StringBuilder();
        while (empties.find()) {
            String value = values.get(empties.group(1));
            empties.appendReplacement(skeleton, value == null || value.isEmpty()
                    ? "" : Matcher.quoteReplacement(empties.group()));
        }
        empties.appendTail(skeleton);
        String cleaned = skeleton.toString()
                .replace("\"\"", "")
                .replace("()", "")
                .replaceAll("[ \\t]{2,}", " ")
                .replaceAll(" ([.,)])", "$1")
                .trim();
        // 2) substitute the remaining placeholders; inserted values are never scanned again
        Matcher matcher = PLACEHOLDER.matcher(cleaned);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(values.getOrDefault(matcher.group(1), "")));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        return "";
    }
}

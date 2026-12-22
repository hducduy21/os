package com.orivo.OS.service;

import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Base layout of notification emails (US-51-BE-2, design prompt D): single column, table based, max 600 px,
 * inline CSS, system fonts, no images, AA contrast, body text 15 px, button at least 44 px high. Every value is
 * HTML-escaped here ({@link HtmlUtils#htmlEscape}); URLs come only from {@link PortalLinks}. Pure static, no Spring.
 *
 * @author Claude Code
 */
public final class EmailLayout {

    /** ISO controls, Unicode line/paragraph separators and bidi controls: removed from the subject. */
    private static final Pattern UNSAFE_SUBJECT = Pattern.compile("[\\p{Cntrl}\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private static final String FONT = "font-family:-apple-system,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;";
    private static final String TEXT_COLOR = "#1f2937";
    private static final String MUTED_COLOR = "#4b5563";
    private static final String BRAND_COLOR = "#1d4ed8";

    private EmailLayout() {
    }

    /**
     * One labelled detail line.
     *
     * @param label the label (bundle text)
     * @param value the formatted value (may contain user text)
     * @author Claude Code
     */
    public record Detail(String label, String value) {
    }

    /**
     * One chat message of a chat unread email (US-58): plain text, escaped by the layout; line breaks become
     * {@code <br>} in HTML.
     *
     * @param sender the sender's display name
     * @param time   the formatted time
     * @param text   the message text (already cut to its maximum length)
     * @author Claude Code
     */
    public record MessageItem(String sender, String time, String text) {
    }

    /**
     * Everything the layout prints, already in the recipient's language. Plain text, not escaped.
     *
     * @param lang           language code for the {@code lang} attribute
     * @param headline       the headline
     * @param greeting       the greeting line
     * @param message        the main message
     * @param details        detail lines (may be empty)
     * @param buttonLabel    the call-to-action text
     * @param buttonUrl      the call-to-action URL
     * @param linkHint       the text before the plain link
     * @param footer         the automatic-message footer
     * @param preferences    the "Manage notification preferences" link text; null = no preferences line
     * @param preferencesUrl the preferences page URL; null = no preferences line (recipient without account)
     * @param brand          the brand name in the header
     * @author Claude Code
     */
    public record Content(String lang, String headline, String greeting, String message, List<Detail> details,
                          String buttonLabel, String buttonUrl, String linkHint, String footer, String preferences,
                          String preferencesUrl, String brand) {
    }

    /**
     * Makes a subject safe for a mail header: control characters, CR/LF and bidi controls removed, whitespace
     * collapsed, cut to {@code max} code points.
     *
     * @param subject the raw subject; null gives an empty string
     * @param max     the maximum length in code points
     * @return the single-line subject
     * @author Claude Code
     */
    public static String singleLine(String subject, int max) {
        if (subject == null) {
            return "";
        }
        String cleaned = UNSAFE_SUBJECT.matcher(subject).replaceAll(" ");
        cleaned = SPACES.matcher(cleaned).replaceAll(" ").strip();
        return NotificationFormat.truncate(cleaned, max);
    }

    /**
     * Renders the plain-text part.
     *
     * @param c the content
     * @return the text body
     * @author Claude Code
     */
    public static String text(Content c) {
        return text(c, List.of(), null);
    }

    /**
     * Renders the plain-text part with a list of chat messages after the main message (US-58).
     *
     * @param c        the content
     * @param messages the messages, oldest first (may be empty)
     * @param moreLine the "and N more" line, or null
     * @return the text body
     * @author Claude Code
     */
    public static String text(Content c, List<MessageItem> messages, String moreLine) {
        StringBuilder out = new StringBuilder();
        out.append(c.headline()).append("\n\n");
        out.append(c.greeting()).append("\n\n");
        out.append(c.message()).append("\n");
        for (MessageItem item : messages) {
            out.append('\n').append(item.sender()).append(" - ").append(item.time()).append('\n')
                    .append(item.text()).append('\n');
        }
        if (moreLine != null && !moreLine.isBlank()) {
            out.append('\n').append(moreLine).append('\n');
        }
        if (!c.details().isEmpty()) {
            out.append('\n');
            for (Detail detail : c.details()) {
                out.append(detail.label()).append(": ").append(detail.value()).append('\n');
            }
        }
        out.append('\n').append(c.buttonLabel()).append(": ").append(c.buttonUrl()).append("\n\n");
        out.append("--\n").append(c.footer()).append('\n');
        if (hasPreferences(c)) {
            out.append(c.preferences()).append(": ").append(c.preferencesUrl()).append('\n');
        }
        return out.toString();
    }

    /**
     * Renders the HTML part.
     *
     * @param c the content
     * @return the HTML document
     * @author Claude Code
     */
    public static String html(Content c) {
        return html(c, List.of(), null);
    }

    /**
     * Renders the HTML part with a list of chat messages after the main message (US-58). Every value is escaped.
     *
     * @param c        the content
     * @param messages the messages, oldest first (may be empty)
     * @param moreLine the "and N more" line, or null
     * @return the HTML document
     * @author Claude Code
     */
    public static String html(Content c, List<MessageItem> messages, String moreLine) {
        StringBuilder out = new StringBuilder(4096);
        out.append("<!DOCTYPE html><html lang=\"").append(esc(c.lang())).append("\"><head>")
                .append("<meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<meta name=\"color-scheme\" content=\"light dark\"><title>").append(esc(c.headline()))
                .append("</title></head>")
                .append("<body style=\"margin:0;padding:0;background-color:#f3f4f6;\">")
                // preview text
                .append("<div style=\"display:none;max-height:0;overflow:hidden;\">").append(esc(c.message()))
                .append("</div>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" ")
                .append("style=\"background-color:#f3f4f6;\"><tr><td align=\"center\" style=\"padding:24px 12px;\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" ")
                .append("style=\"max-width:600px;background-color:#ffffff;border-radius:8px;\">");
        appendHeader(out, c);
        appendBody(out, c, messages, moreLine);
        appendFooter(out, c);
        out.append("</table></td></tr></table></body></html>");
        return out.toString();
    }

    private static void appendHeader(StringBuilder out, Content c) {
        out.append("<tr><td style=\"padding:20px 32px;border-bottom:1px solid #e5e7eb;").append(FONT)
                .append("font-size:20px;font-weight:700;color:").append(BRAND_COLOR).append(";\">")
                .append(esc(c.brand())).append("</td></tr>");
    }

    private static void appendBody(StringBuilder out, Content c, List<MessageItem> messages, String moreLine) {
        String paragraph = FONT + "font-size:15px;line-height:1.6;color:" + TEXT_COLOR + ";margin:0 0 16px 0;";
        out.append("<tr><td style=\"padding:28px 32px 8px 32px;\">")
                .append("<h1 style=\"").append(FONT).append("font-size:22px;line-height:1.3;color:").append(TEXT_COLOR)
                .append(";margin:0 0 20px 0;\">").append(esc(c.headline())).append("</h1>")
                .append("<p style=\"").append(paragraph).append("\">").append(esc(c.greeting())).append("</p>")
                .append("<p style=\"").append(paragraph).append("\">").append(multiline(c.message())).append("</p>");
        appendMessages(out, messages, moreLine);
        if (!c.details().isEmpty()) {
            out.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" ")
                    .append("style=\"margin:0 0 24px 0;background-color:#f9fafb;border:1px solid #e5e7eb;")
                    .append("border-radius:6px;\">");
            for (Detail detail : c.details()) {
                out.append("<tr><td style=\"padding:8px 16px;").append(FONT).append("font-size:14px;color:")
                        .append(MUTED_COLOR).append(";width:40%;vertical-align:top;\">").append(esc(detail.label()))
                        .append("</td><td style=\"padding:8px 16px;").append(FONT).append("font-size:14px;color:")
                        .append(TEXT_COLOR).append(";font-weight:600;word-break:break-word;\">")
                        .append(multiline(detail.value())).append("</td></tr>");
            }
            out.append("</table>");
        }
        String url = esc(c.buttonUrl());
        out.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" ")
                .append("style=\"margin:0 0 20px 0;\"><tr><td style=\"border-radius:6px;background-color:")
                .append(BRAND_COLOR).append(";\"><a href=\"").append(url).append("\" style=\"display:inline-block;")
                .append("padding:13px 24px;min-height:18px;line-height:18px;").append(FONT)
                .append("font-size:15px;font-weight:600;color:#ffffff;text-decoration:none;border-radius:6px;\">")
                .append(esc(c.buttonLabel())).append("</a></td></tr></table>")
                .append("<p style=\"").append(FONT).append("font-size:13px;line-height:1.5;color:").append(MUTED_COLOR)
                .append(";margin:0 0 24px 0;\">").append(esc(c.linkHint())).append("<br><a href=\"").append(url)
                .append("\" style=\"color:").append(BRAND_COLOR).append(";word-break:break-all;\">").append(url)
                .append("</a></p></td></tr>");
    }

    private static void appendMessages(StringBuilder out, List<MessageItem> messages, String moreLine) {
        if (messages.isEmpty() && (moreLine == null || moreLine.isBlank())) {
            return;
        }
        out.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" ")
                .append("style=\"margin:0 0 24px 0;background-color:#f9fafb;border:1px solid #e5e7eb;")
                .append("border-radius:6px;\">");
        for (MessageItem item : messages) {
            out.append("<tr><td style=\"padding:10px 16px;border-bottom:1px solid #e5e7eb;").append(FONT)
                    .append("\"><div style=\"font-size:13px;color:").append(MUTED_COLOR).append(";margin:0 0 4px 0;\">")
                    .append("<strong style=\"color:").append(TEXT_COLOR).append(";\">").append(esc(item.sender()))
                    .append("</strong> &middot; ").append(esc(item.time())).append("</div>")
                    .append("<div style=\"font-size:15px;line-height:1.5;color:").append(TEXT_COLOR)
                    .append(";word-break:break-word;\">").append(multiline(item.text())).append("</div></td></tr>");
        }
        if (moreLine != null && !moreLine.isBlank()) {
            out.append("<tr><td style=\"padding:10px 16px;").append(FONT).append("font-size:14px;color:")
                    .append(MUTED_COLOR).append(";\">").append(esc(moreLine)).append("</td></tr>");
        }
        out.append("</table>");
    }

    private static void appendFooter(StringBuilder out, Content c) {
        out.append("<tr><td style=\"padding:16px 32px 24px 32px;border-top:1px solid #e5e7eb;").append(FONT)
                .append("font-size:13px;line-height:1.5;color:").append(MUTED_COLOR).append(";\">")
                .append(esc(c.footer()));
        if (hasPreferences(c)) {
            out.append("<br><a href=\"").append(esc(c.preferencesUrl())).append("\" style=\"color:")
                    .append(BRAND_COLOR).append(";\">").append(esc(c.preferences())).append("</a>");
        }
        out.append("</td></tr>");
    }

    private static boolean hasPreferences(Content c) {
        return c.preferences() != null && c.preferencesUrl() != null;
    }

    private static String multiline(String text) {
        return esc(text).replace("\r\n", "\n").replace("\r", "\n").replace("\n", "<br>");
    }

    private static String esc(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }
}
